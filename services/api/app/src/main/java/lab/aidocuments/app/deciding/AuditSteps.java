package lab.aidocuments.app.deciding;

import java.util.ArrayList;
import java.util.List;
import lab.aidocuments.app.readings.GatewayClient;
import lab.aidocuments.core.deciding.Decision;
import lab.aidocuments.core.deciding.ModelAnswer;
import lab.aidocuments.core.deciding.RuleResult;
import lab.aidocuments.core.rules.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A decision as audit steps (ADR 0041), in the order they happened: each fixed rule, each model
 * call, each model rule, then the outcome. What a step was goes in {@code detail}, plain; the
 * values compared and the model's evidence go in {@code secret}, to be encrypted.
 */
final class AuditSteps {

    /** One row of {@code audit_steps}, before its secret is encrypted. */
    record Step(
            String kind,
            @Nullable String ruleId,
            @Nullable String result,
            ObjectNode detail,
            @Nullable ObjectNode secret) {}

    /** One {@code /check} call: the document, the rules asked about, and the gateway's answer. */
    record ModelCall(String document, List<String> ruleIds, GatewayClient.Check check) {
        ModelCall {
            ruleIds = List.copyOf(ruleIds);
        }
    }

    private AuditSteps() {}

    static List<Step> of(Decision decision, List<ModelCall> calls, JsonMapper json) {
        List<Step> steps = new ArrayList<>();
        for (RuleResult result : decision.results()) {
            if (result instanceof RuleResult.Fixed fixed) {
                steps.add(fixed(fixed, json));
            }
        }
        for (ModelCall call : calls) {
            steps.add(call(call, json));
        }
        for (RuleResult result : decision.results()) {
            if (result instanceof RuleResult.Model model) {
                steps.add(model(model, json));
            }
        }
        steps.add(outcome(decision, json));
        return steps;
    }

    private static Step fixed(RuleResult.Fixed rule, JsonMapper json) {
        ObjectNode detail = json.createObjectNode()
                .put("check", rule.check())
                .put("ifFails", Words.of(rule.ifFails()))
                .put("reason", rule.reason());
        strings(detail.putArray("fields"), rule.fields());
        strings(detail.putArray("missing"), rule.missing());
        ObjectNode secret = json.createObjectNode();
        ArrayNode values = secret.putArray("values");
        for (Value value : rule.values()) {
            switch (value) {
                case Value.Text text -> values.add(text.text());
                case Value.Amount amount -> values.add(amount.amount());
                case Value.Day day -> values.add(day.day().toString());
            }
        }
        return new Step("fixed-rule", rule.id(), Words.of(rule.result()), detail, secret);
    }

    private static Step call(ModelCall call, JsonMapper json) {
        GatewayClient.Check check = call.check();
        ObjectNode detail = json.createObjectNode()
                .put("document", call.document())
                .put("provider", check.provider())
                .put("model", check.model())
                .put("modelVersion", check.modelVersion())
                .put("pages", check.pages())
                .put("durationMs", check.durationMs());
        strings(detail.putArray("rules"), call.ruleIds());
        return new Step("model-call", null, null, detail, null);
    }

    private static Step model(RuleResult.Model rule, JsonMapper json) {
        ObjectNode detail = json.createObjectNode()
                .put("document", rule.document())
                .put("ifFails", Words.of(rule.ifFails()))
                .put("reason", rule.reason());
        ObjectNode secret = null;
        switch (rule.answer()) {
            case null -> detail.put("answer", "not-asked");
            case ModelAnswer.Given given -> {
                detail.put("answer", given.yes() ? "yes" : "no");
                secret = json.createObjectNode()
                        .put("evidence", given.evidence())
                        .put("page", given.page());
            }
            case ModelAnswer.Unsure unsure -> {
                // The gateway's reason and detail never quote the document.
                detail.put("answer", "unsure").put("unsureReason", unsure.reason());
                if (unsure.detail() != null) {
                    detail.put("unsureDetail", unsure.detail());
                }
            }
        }
        return new Step("model-rule", rule.id(), Words.of(rule.result()), detail, secret);
    }

    private static Step outcome(Decision decision, JsonMapper json) {
        ObjectNode detail = json.createObjectNode().put("outcome", Words.of(decision.outcome()));
        strings(detail.putArray("reasons"), decision.reasons());
        strings(
                detail.putArray("escalations"),
                decision.escalations().stream().map(Words::of).sorted().toList());
        return new Step("outcome", null, null, detail, null);
    }

    private static void strings(ArrayNode array, List<String> values) {
        values.forEach(array::add);
    }
}
