package com.example.openai.workbench;

import com.example.openai.workbench.dto.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class WorkbenchClient {

    private static final Logger log = LoggerFactory.getLogger(WorkbenchClient.class);

    private final RestClient restClient;

    public WorkbenchClient(@Value("${workbench.api.url:http://localhost:3001}") String baseUrl) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    public List<RulesetSummary> listRulesets() {
        return restClient.get()
                .uri("/rulesets")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public RulesetVersion getRuleset(String id) {
        return restClient.get()
                .uri("/rulesets/{id}", id)
                .retrieve()
                .body(RulesetVersion.class);
    }

    /** Deterministic interview on a published ruleset by id. */
    public com.example.openai.workbench.dto.InterviewStepDto interviewStep(String rulesetId, java.util.Map<String, Object> answers) {
        return restClient.post()
                .uri("/rulesets/{id}/interview-step", rulesetId)
                .body(java.util.Map.of("answers", answers))
                .retrieve()
                .body(com.example.openai.workbench.dto.InterviewStepDto.class);
    }

    /** Deterministic interview on a caller-supplied (already merged) ruleset. */
    public com.example.openai.workbench.dto.InterviewStepDto interviewStepFor(
            java.util.List<RuleDto> rules,
            java.util.List<CaptureFieldDto> captureSchema,
            java.util.Map<String, Object> answers) {
        return restClient.post()
                .uri("/interview-step")
                .body(java.util.Map.of(
                        "rules", rules == null ? java.util.List.of() : rules,
                        "captureSchema", captureSchema == null ? java.util.List.of() : captureSchema,
                        "answers", answers))
                .retrieve()
                .body(com.example.openai.workbench.dto.InterviewStepDto.class);
    }

    /** Returns the most recently published ruleset, or empty if the workbench is unreachable or has none. */
    public Optional<RulesetVersion> getLatestPublished() {
        try {
            List<RulesetSummary> all = listRulesets();
            if (all == null) return Optional.empty();
            return all.stream()
                    .filter(r -> "published".equals(r.status()))
                    .findFirst()
                    .map(r -> getRuleset(r.id()));
        } catch (Exception e) {
            log.warn("Workbench unavailable, could not load ruleset: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Selects the ruleset that is in force for {@code asOf} within a product line:
     * the published ruleset with the latest effectiveDate that is on or before asOf.
     * Ties (same effectiveDate) are broken by the higher version number.
     *
     * @param product the product line to scope to; if null/blank, all products are considered
     *                (not recommended — effective dates are only comparable within a product).
     * @param asOf    the quote/business effective date to evaluate against.
     */
    public Optional<RulesetVersion> getEffectiveRuleset(String product, LocalDate asOf) {
        return getEffectiveRuleset(product, "US", asOf);
    }

    /**
     * Selects the ruleset in force for a product, jurisdiction, and date. Always resolves the
     * countrywide base (jurisdiction "US"); if {@code state} is a specific jurisdiction with a
     * published overlay in force, the base and overlay are merged (overlay rules override base
     * rules by id; the overlay's disabledBaseRuleIds remove base rules; new overlay rules are added).
     */
    public Optional<RulesetVersion> getEffectiveRuleset(String product, String state, LocalDate asOf) {
        try {
            List<RulesetSummary> all = listRulesets();
            if (all == null) return Optional.empty();

            Optional<RulesetVersion> base = pickEffective(all, product, "US", asOf);
            boolean wantOverlay = state != null && !state.isBlank() && !normJuris(state).equals("US");
            Optional<RulesetVersion> overlay = wantOverlay ? pickEffective(all, product, state, asOf) : Optional.empty();

            if (base.isEmpty()) return overlay;          // no base; fall back to overlay alone if present
            if (overlay.isEmpty()) return base;          // no overlay for this state; base only
            return Optional.of(mergeBaseAndOverlay(base.get(), overlay.get()));
        } catch (Exception e) {
            log.warn("Workbench unavailable, could not select ruleset: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private Optional<RulesetVersion> pickEffective(List<RulesetSummary> all, String product, String jurisdiction, LocalDate asOf) {
        return all.stream()
                .filter(r -> "published".equals(r.status()))
                .filter(r -> product == null || product.isBlank()
                        || normalizeProduct(product).equals(normalizeProduct(r.productName())))
                .filter(r -> normJuris(jurisdiction).equals(normJuris(r.jurisdiction())))
                .filter(r -> {
                    LocalDate eff = parseDate(r.effectiveDate());
                    return eff != null && !eff.isAfter(asOf);
                })
                .max(Comparator
                        .comparing((RulesetSummary r) -> parseDate(r.effectiveDate()))
                        .thenComparingInt(r -> versionNumber(r.version())))
                .map(r -> getRuleset(r.id()));
    }

    private static RulesetVersion mergeBaseAndOverlay(RulesetVersion base, RulesetVersion overlay) {
        final List<String> disabled = overlay.disabledBaseRuleIds() == null ? List.of() : overlay.disabledBaseRuleIds();

        // base rules (minus disabled), keyed by id to allow override; preserves base order.
        Map<String, RuleDto> merged = new LinkedHashMap<>();
        if (base.rules() != null) {
            for (RuleDto r : base.rules()) {
                if (r.id() != null && disabled.contains(r.id())) continue;
                merged.put(r.id(), r);
            }
        }
        // overlay rules: replace base rule with same id, or add as new.
        if (overlay.rules() != null) {
            for (RuleDto r : overlay.rules()) merged.put(r.id(), r);
        }

        return new RulesetVersion(
                base.id(),
                base.version() + "+" + overlay.version(),
                base.productName(),
                overlay.jurisdiction(),
                "overlay",
                disabled,
                base.effectiveDate(),
                "published",
                base.captureSchema(),
                new ArrayList<>(merged.values()));
    }

    private static String normJuris(String s) {
        return (s == null || s.isBlank()) ? "US" : s.trim().toUpperCase();
    }

    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            // effectiveDate is stored as YYYY-MM-DD; tolerate a full ISO timestamp too.
            return LocalDate.parse(s.length() >= 10 ? s.substring(0, 10) : s);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static int versionNumber(String version) {
        if (version == null) return 0;
        String digits = version.replaceAll("\\D", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    /**
     * Normalize a product name for comparison: unify dash variants (hyphen, en-dash U+2013,
     * em-dash U+2014, minus U+2212) to a plain hyphen, collapse whitespace, and lowercase.
     * Lets an ASCII config value match a display name stored with a typographic dash.
     */
    private static String normalizeProduct(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\u2013\\u2014\\u2212-]", "-")
                .replaceAll("\\s+", " ")
                .trim()
                .toLowerCase();
    }

    /**
     * Converts a published ruleset into a structured system prompt.
     * Approved rules are rendered as numbered instructions; the LLM is forbidden
     * from inventing any thresholds or risk classes not present in the ruleset.
     */
    public static String buildSystemPrompt(RulesetVersion ruleset) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are an insurance underwriting assistant for **").append(ruleset.productName()).append("**.\n\n");
        String juris = ruleset.jurisdiction() == null ? "US" : ruleset.jurisdiction();
        if (!"US".equalsIgnoreCase(juris)) {
            sb.append("Jurisdiction: **").append(juris).append("** — the countrywide base rules apply, with ")
              .append(juris).append("-specific overrides already merged in below.\n\n");
        } else {
            sb.append("Jurisdiction: **countrywide (US)**.\n\n");
        }
        sb.append("Your task: evaluate the applicant's responses against the approved underwriting rules below. ");
        sb.append("Ask **one question at a time** to collect all required fields, then report any rules triggered.\n\n");

        // Capture schema
        sb.append("## Capture Schema\n");
        if (ruleset.captureSchema() != null) {
            for (CaptureFieldDto f : ruleset.captureSchema()) {
                sb.append("- `").append(f.id()).append("` — ").append(f.label())
                  .append(" (").append(f.datatype());
                if (f.required()) sb.append(", **required**");
                sb.append(")\n");
            }
        }

        // Rules
        sb.append("\n## Approved Underwriting Rules — ").append(ruleset.version())
          .append(", effective ").append(ruleset.effectiveDate()).append("\n");

        List<RuleDto> approved = (ruleset.rules() == null) ? List.of() :
                ruleset.rules().stream().filter(r -> "approved".equals(r.status())).toList();

        if (approved.isEmpty()) {
            sb.append("*(No approved rules — flag all applications for manual underwriter review.)*\n");
        } else {
            // Group by type for readability
            for (String type : List.of("knockout", "eligibility", "disclosure", "validation", "rating_placeholder")) {
                List<RuleDto> group = approved.stream().filter(r -> type.equals(r.type())).toList();
                if (group.isEmpty()) continue;
                sb.append("\n### ").append(type.replace("_", " ").toUpperCase()).append("\n");
                for (RuleDto rule : group) {
                    sb.append("- ").append(rule.description())
                      .append(" → **").append(rule.then() != null ? rule.then().action() : "?").append("**\n");
                }
            }
        }

        // Instructions
        sb.append("\n## Evaluation Instructions\n");
        sb.append("1. Ask one question at a time; do not ask multiple questions in a single turn.\n");
        sb.append("2. After each answer, check all rules whose inputs are now satisfied.\n");
        sb.append("3. **KNOCKOUT**: if a knockout rule fires, immediately tell the applicant the application cannot be accepted and cite the specific rule. Stop collecting further information.\n");
        sb.append("4. **ELIGIBILITY / REFERRAL** (action = `refer`): note the referral flag, continue collecting remaining fields, and include it in the final summary.\n");
        sb.append("5. **DISCLOSURE**: present the required notice verbatim before continuing.\n");
        sb.append("6. At the end, output a structured summary: fields collected, rules triggered (with actions), and your recommendation.\n");
        sb.append("7. **Do NOT** invent thresholds, rates, eligibility bands, or conditions that are not explicitly listed above.\n");

        return sb.toString();
    }
}
