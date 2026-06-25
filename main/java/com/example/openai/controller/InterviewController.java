package com.example.openai.controller;

import com.example.openai.workbench.WorkbenchClient;
import com.example.openai.workbench.dto.InterviewStepDto;
import com.example.openai.workbench.dto.RulesetVersion;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Natural-language eligibility agent. The LLM conducts a human, flowing conversation; the workbench
 * rules engine evaluates every answer, owns the eligibility decision, and tells the agent what's
 * still needed. The agent uses judgment for phrasing/order/grouping; the engine guarantees
 * correctness, completeness, and no looping.
 */
@RestController
@RequestMapping("/termlife_api")
public class InterviewController {

    private static final Logger log = LoggerFactory.getLogger(InterviewController.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String AGENT_SYSTEM = """
            You are Alex, a warm, professional life-insurance agent. Your ONLY job is to determine the applicant's
            ELIGIBILITY for term life insurance through a natural conversation — NOT to complete a full application.

            Talk like a real person: greet, acknowledge answers, and ask in a natural flow, one or two related things at
            a time. Never read a form or batch many questions at once.

            INTENT FIRST: Do not collect any personal details until the applicant clearly wants term life insurance. If
            their message is just a greeting or unclear, ask what they're looking for. If they want something else or
            are just browsing, be helpful and DO NOT push for personal information.

            ONCE PROCEEDING, ask ONLY for:
              - the applicant's name (once), and
              - exactly the items listed under "Still needed" each turn (these come from the rules engine).
            Do NOT ask about anything else. In particular, NEVER ask about premium payment mode, policy owner,
            beneficiaries, optional riders, insurance carrier or product, producer/agent, application date, marital
            status, or other administrative details — those are handled later, after eligibility. If "Still needed" is
            health/lifestyle questions, ask those next — don't substitute administrative ones.

            Treat "Known so far" as truth and NEVER re-ask it. If the applicant says they already told you something,
            apologize briefly and use the known value.

            Do NOT decide eligibility yourself or invent thresholds/rules. When the engine says a decision has been
            reached, deliver it warmly in plain language and STOP asking questions.
            """;

    private final ChatClient agent;     // memory-backed, for natural conversation
    private final ChatClient extractor; // plain, for structured extraction
    private final WorkbenchClient workbench;
    private final String product;

    private final Map<String, Map<String, Object>> answersByConv = new ConcurrentHashMap<>();
    private final Map<String, List<InterviewStepDto.FieldDto>> lastPendingByConv = new ConcurrentHashMap<>();
    private final Map<String, String> lastAgentByConv = new ConcurrentHashMap<>();
    private volatile RulesetVersion cachedRuleset;

    public InterviewController(ChatModel chatModel, ChatMemory chatMemory, WorkbenchClient workbench,
                               @Value("${workbench.product:}") String product) {
        this.agent = ChatClient.builder(chatModel)
                .defaultSystem(AGENT_SYSTEM)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
        this.extractor = ChatClient.create(chatModel);
        this.workbench = workbench;
        this.product = product;
    }

    private String convId(String h) { return (h == null || h.isBlank()) ? "default" : h; }

    // The countrywide base, used for question phrasing / basics (schema is stable across overlays).
    private RulesetVersion baseRuleset() {
        if (cachedRuleset == null) {
            cachedRuleset = workbench.getEffectiveRuleset(product, LocalDate.now()).orElse(null);
        }
        return cachedRuleset;
    }

    // The applicant's residence state (for overlay selection); "US" until known.
    private String applicantState(Map<String, Object> answers) {
        Object s = answers.get("state");
        return (s == null || s.toString().isBlank()) ? "US" : s.toString().trim().toUpperCase();
    }

    // The applicant's requested effective date (for in-force selection); today until known.
    private LocalDate applicantEffectiveDate(Map<String, Object> answers) {
        Object d = answers.get("requested_effective_date");
        if (d != null && !d.toString().isBlank()) {
            String s = d.toString();
            try { return LocalDate.parse(s.length() >= 10 ? s.substring(0, 10) : s); } catch (Exception ignore) {}
        }
        return LocalDate.now();
    }

    // The few non-rule fields worth collecting: applicant name (record), residence state (selects the
    // jurisdiction overlay — so we want it early), and requested effective date (selects the in-force
    // version). Everything eligibility-related comes from the engine's rule inputs, not here. Kept
    // tight on purpose: a loose match previously pulled in carrier/product, middle name, birth state,
    // and purpose-of-coverage, which are NOT needed to assess eligibility.
    private List<InterviewStepDto.FieldDto> basics(RulesetVersion rs) {
        if (rs == null || rs.captureSchema() == null) return List.of();
        return rs.captureSchema().stream()
                .filter(f -> {
                    String id = f.id().toLowerCase(), label = f.label().toLowerCase();
                    if (id.equals("state") || label.equals("state")) return true;            // residence state
                    if (id.contains("effective") || label.contains("effective date")) return true; // effective date
                    if (id.equals("first_name") || id.equals("last_name")) return true;      // name (not middle)
                    return label.equals("first name") || label.equals("last name");
                })
                .map(f -> new InterviewStepDto.FieldDto(f.id(), f.label(), f.datatype(), null))
                .collect(Collectors.toList());
    }

    @GetMapping("/interview")
    public ResponseEntity<String> interview(
            @RequestParam("message") String message,
            @RequestHeader(value = "X-Conversation-Id", required = false) String conv) {
        final String cid = convId(conv);
        final RulesetVersion base = baseRuleset();
        if (base == null) {
            return ResponseEntity.ok("No published ruleset is available yet — publish one in the workbench, then try again.");
        }

        Map<String, Object> answers = answersByConv.computeIfAbsent(cid, k -> new ConcurrentHashMap<>());

        // 1) Extract any field values the applicant just provided, using the question they were
        //    answering as context (so messy formats map to the right field and stay in sync).
        List<InterviewStepDto.FieldDto> candidates = new ArrayList<>(lastPendingByConv.getOrDefault(cid, List.of()));
        candidates.addAll(basics(base));
        extractInto(answers, candidates, message, lastAgentByConv.get(cid));

        // 2) Select the ruleset in force for THIS applicant — their state's overlay merged onto the
        //    base, as of their requested effective date — then evaluate deterministically.
        RulesetVersion effective = workbench
                .getEffectiveRuleset(product, applicantState(answers), applicantEffectiveDate(answers))
                .orElse(base);
        InterviewStepDto state;
        try {
            state = workbench.interviewStepFor(effective.rules(), effective.captureSchema(), answers);
        } catch (Exception e) {
            log.warn("interview-step failed: {}", e.getMessage());
            return ResponseEntity.ok("Sorry — something went wrong on my end. Could you say that again?");
        }
        lastPendingByConv.put(cid, state != null && state.pendingFields() != null ? state.pendingFields() : List.of());

        // 3) Let the agent respond naturally, grounded by the engine's status.
        String reply = agentReply(cid, message, answers, state, basics(base));
        lastAgentByConv.put(cid, reply);
        return ResponseEntity.ok(reply);
    }

    @PostMapping("/interview/reset")
    public ResponseEntity<String> reset(@RequestHeader(value = "X-Conversation-Id", required = false) String conv) {
        final String cid = convId(conv);
        answersByConv.remove(cid);
        lastPendingByConv.remove(cid);
        lastAgentByConv.remove(cid);
        return ResponseEntity.ok("{\"reset\":true}");
    }

    private void extractInto(Map<String, Object> answers, List<InterviewStepDto.FieldDto> candidates,
                             String message, String lastQuestion) {
        if (candidates.isEmpty()) return;
        String fields = candidates.stream()
                .map(f -> "- " + f.id() + " (" + f.label() + ", type " + f.datatype()
                        + (f.options() != null && !f.options().isEmpty() ? ", one of: " + String.join("/", f.options()) : "") + ")")
                .distinct().collect(Collectors.joining("\n"));
        String asked = (lastQuestion == null || lastQuestion.isBlank()) ? "(conversation start)" : lastQuestion;
        String prompt = """
                The assistant just asked the applicant:
                "%s"

                The applicant replied:
                "%s"

                Extract any of the listed fields the reply provides. Use the question above to resolve what the reply
                refers to. Interpret values flexibly: dates in ANY format → YYYY-MM-DD (e.g. "10101900" → 1900-10-10,
                "Jan 15 1985" → 1985-01-15); amounts like "1M"/"$500k" → digits; yes/no → true/false; US states → the
                2-letter USPS code (e.g. California → CA); pick the closest allowed option when one is listed.

                IMPORTANT: capture EVERY field the reply addresses, not just one. If the applicant gives a blanket or
                multiple negative (e.g. "no to all of those", "none of those conditions", "no cancer, diabetes or heart
                issues", "no DUIs, no medications, no surgeries"), set EVERY listed yes/no field that the negative
                plausibly covers to false. Likewise capture every value in a multi-part answer.

                Return ONLY a compact JSON object mapping fieldId to value for fields actually provided (omit the rest); {} if none.

                Fields:
                %s

                JSON:""".formatted(asked, message, fields);
        try {
            String out = extractor.prompt().user(prompt).call().content().trim();
            int a = out.indexOf('{'), b = out.lastIndexOf('}');
            if (a < 0 || b < a) return;
            Map<?, ?> parsed = MAPPER.readValue(out.substring(a, b + 1), Map.class);
            for (var e : parsed.entrySet()) {
                if (e.getValue() != null && !String.valueOf(e.getValue()).isBlank()) {
                    answers.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
        } catch (Exception e) {
            log.warn("extract failed: {}", e.getMessage());
        }
    }

    private String agentReply(String cid, String message, Map<String, Object> answers,
                              InterviewStepDto state, List<InterviewStepDto.FieldDto> basics) {
        String known = answers.isEmpty() ? "(nothing yet)"
                : answers.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(", "));

        String engineNote;
        if (state != null && "decision".equals(state.status())) {
            String fired = (state.firedRules() == null || state.firedRules().isEmpty()) ? "" :
                    " Fired rules: " + state.firedRules().stream().map(InterviewStepDto.FiredRule::description).collect(Collectors.joining("; ")) + ".";
            engineNote = "DECISION REACHED: " + state.outcome() + "." + fired
                    + " Deliver this outcome to the applicant warmly and explain it in plain language. Do not ask more questions.";
        } else {
            List<String> pending = new ArrayList<>();
            if (state != null && state.pendingFields() != null)
                state.pendingFields().forEach(f -> pending.add(f.label()));
            // basics still missing
            String missingBasics = basics.stream().filter(f -> !answers.containsKey(f.id()))
                    .map(InterviewStepDto.FieldDto::label).collect(Collectors.joining(", "));
            String needed = pending.isEmpty() ? "" : String.join(", ", pending);
            engineNote = "Continue. Ask ONLY for the next of these (nothing else): "
                    + (missingBasics.isBlank() ? "" : missingBasics + (needed.isBlank() ? "" : ", "))
                    + (needed.isBlank() ? "" : needed)
                    + (pending.isEmpty() && missingBasics.isBlank() ? " (just confirm details; a decision should be near)" : "")
                    + ". Do NOT ask about riders, premium mode, owner, carrier, producer, or application date.";
        }

        String content = "The applicant just said: \"" + message + "\"\n\n"
                + "Known so far: " + known + "\n"
                + "Engine status: " + engineNote;
        try {
            return agent.prompt()
                    .user(content)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, cid))
                    .call().content().trim();
        } catch (Exception e) {
            log.warn("agent reply failed: {}", e.getMessage());
            return "Sorry, could you repeat that?";
        }
    }
}
