package com.example.openai.controller;

import com.example.openai.workbench.WorkbenchClient;
import com.example.openai.workbench.dto.RulesetVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/termlife_api")
public class DecisionEngineApp {

    private static final Logger log = LoggerFactory.getLogger(DecisionEngineApp.class);

    private static final String FALLBACK_SYSTEM_PROMPT =
            "You are an insurance underwriting assistant. " +
            "No underwriting ruleset is in force for the requested product/date. " +
            "Collect applicant information and flag every application for manual underwriter review. " +
            "Do NOT make accept/decline decisions until an in-force ruleset is loaded.";

    private final ChatClient chatClient;
    private final WorkbenchClient workbenchClient;

    // The product line this chatbot serves. Effective-date selection is scoped to it so a
    // different product's ruleset can never be loaded here. Blank = any product (not recommended).
    private final String product;

    // volatile so reload is visible immediately across threads
    private volatile String systemPrompt = FALLBACK_SYSTEM_PROMPT;
    private volatile String loadedRulesetId = null;
    private volatile String loadedRulesetVersion = null;
    private volatile String loadedEffectiveDate = null;
    private volatile String loadedJurisdiction = "US";
    private volatile LocalDate loadedAsOf = null;

    public DecisionEngineApp(
            ChatClient.Builder chatClientBuilder,
            ChatMemory chatMemory,
            WorkbenchClient workbenchClient,
            @Value("${workbench.product:}") String product) {
        Advisor loggerAdvisor = new SimpleLoggerAdvisor();
        Advisor memoryAdvisor = MessageChatMemoryAdvisor.builder(chatMemory).build();
        this.chatClient = chatClientBuilder
                .defaultAdvisors(List.of(loggerAdvisor, memoryAdvisor))
                .build();
        this.workbenchClient = workbenchClient;
        this.product = product;
        loadRuleset("US", LocalDate.now());
    }

    /**
     * Load the ruleset in force for the given jurisdiction and date: the countrywide base merged
     * with the state overlay (if any), latest effectiveDate <= asOf, within the configured product.
     * Falls back to a safe prompt if none is in force.
     */
    private synchronized void loadRuleset(String state, LocalDate asOf) {
        Optional<RulesetVersion> maybe = workbenchClient.getEffectiveRuleset(product, state, asOf);
        if (maybe.isPresent()) {
            RulesetVersion ruleset = maybe.get();
            this.systemPrompt = WorkbenchClient.buildSystemPrompt(ruleset);
            this.loadedRulesetId = ruleset.id();
            this.loadedRulesetVersion = ruleset.version();
            this.loadedEffectiveDate = ruleset.effectiveDate();
            this.loadedJurisdiction = ruleset.jurisdiction() == null ? "US" : ruleset.jurisdiction();
            this.loadedAsOf = asOf;
            log.info("Loaded ruleset {} — {} {} (jurisdiction {}, effective {}) in force as of {}",
                    ruleset.id(), ruleset.productName(), ruleset.version(), this.loadedJurisdiction, ruleset.effectiveDate(), asOf);
        } else {
            this.systemPrompt = FALLBACK_SYSTEM_PROMPT;
            this.loadedRulesetId = null;
            this.loadedRulesetVersion = null;
            this.loadedEffectiveDate = null;
            this.loadedJurisdiction = state;
            this.loadedAsOf = asOf;
            log.warn("No ruleset in force for product='{}' jurisdiction='{}' as of {} — using fallback prompt", product, state, asOf);
        }
    }

    /** Conversational underwriting endpoint. Uses the currently loaded ruleset as the system prompt. */
    @GetMapping("/eapp")
    public ResponseEntity<String> chat(@RequestParam("message") String message) {
        return ResponseEntity.ok(
                chatClient.prompt()
                        .system(systemPrompt)
                        .user(message)
                        .call()
                        .content()
        );
    }

    /**
     * Hot-reload the ruleset from the workbench without restarting the service.
     * Optionally pass ?effectiveDate=YYYY-MM-DD to load the ruleset in force for a future/past
     * business date (e.g. quoting a policy effective next month). Defaults to today.
     */
    @PostMapping("/reload-ruleset")
    public ResponseEntity<String> reloadRuleset(
            @RequestParam(value = "effectiveDate", required = false) String effectiveDate,
            @RequestParam(value = "state", required = false) String state) {
        LocalDate asOf;
        try {
            asOf = (effectiveDate == null || effectiveDate.isBlank()) ? LocalDate.now() : LocalDate.parse(effectiveDate);
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body("Invalid effectiveDate '" + effectiveDate + "' — expected YYYY-MM-DD");
        }
        String juris = (state == null || state.isBlank()) ? "US" : state.trim();
        loadRuleset(juris, asOf);
        if (loadedRulesetId != null) {
            return ResponseEntity.ok(String.format(
                    "Loaded %s (jurisdiction %s, effective %s) — in force as of %s [product: %s]",
                    loadedRulesetVersion, loadedJurisdiction, loadedEffectiveDate, asOf, product.isBlank() ? "any" : product));
        }
        return ResponseEntity.ok(String.format(
                "No ruleset in force for product='%s' jurisdiction='%s' as of %s. Is the workbench running and a base ruleset published with an effective date on or before %s?",
                product.isBlank() ? "any" : product, juris, asOf, asOf));
    }

    /** Returns which ruleset is currently active and the criteria used to select it. */
    @GetMapping("/ruleset-info")
    public ResponseEntity<String> rulesetInfo() {
        if (loadedRulesetId != null) {
            return ResponseEntity.ok(String.format(
                    "Active: %s (jurisdiction %s, effective %s, id %s) — product '%s', in force as of %s",
                    loadedRulesetVersion, loadedJurisdiction, loadedEffectiveDate, loadedRulesetId,
                    product.isBlank() ? "any" : product, loadedAsOf));
        }
        return ResponseEntity.ok(String.format(
                "No ruleset in force (fallback prompt active). product='%s', as of %s.",
                product.isBlank() ? "any" : product, loadedAsOf));
    }
}
