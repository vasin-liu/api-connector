package com.suntek.apiconnector.runtime.protocol;

import com.suntek.apiconnector.core.flow.StepOutcomeType;
import com.suntek.apiconnector.core.flow.VariableScope;
import com.suntek.apiconnector.core.value.DataValue;
import com.suntek.apiconnector.runtime.compile.PlanCompiler;
import com.suntek.apiconnector.runtime.pipeline.PipelineExecutor;
import com.suntek.apiconnector.runtime.plan.ExecutionPlan;
import com.suntek.apiconnector.runtime.secret.CredentialResolver;
import com.suntek.apiconnector.runtime.secret.MapSecretProvider;
import com.suntek.apiconnector.runtime.secret.SecretSinkPolicy;
import com.suntek.apiconnector.runtime.state.DefaultVariableRuntime;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArtemisSigningProtocolTest {
    private static final String NEGATIVE_FIXTURE_PROPERTY = "artemis.verifyNegative";

    @Test
    void getSigningCheckpointsMatch() {
        verify(ProtocolDefinitions.hikvisionArtemis(), false);
    }

    @Test
    void postSigningCheckpointsMatch() {
        String yaml = Boolean.getBoolean(NEGATIVE_FIXTURE_PROPERTY)
                ? negativePostFixture() : ProtocolDefinitions.hikvisionArtemisPost();
        verify(yaml, true);
    }

    @Test
    void alteredCanonicalQueryReportsOnlyTheFirstCheckpoint() {
        assertThatThrownBy(() -> verify(negativePostFixture(), true))
                .isInstanceOf(AssertionError.class)
                .hasMessage("hikvision-artemis-post: canonical query mismatch");
    }

    private static String negativePostFixture() {
        return ProtocolDefinitions.hikvisionArtemisPost().replace("value: \"20\"", "value: \"21\"");
    }

    private static void verify(String yaml, boolean post) {
        var plan = PlanCompiler.compile(yaml);
        var variables = new DefaultVariableRuntime(plan.variables());
        var memory = new MapSecretProvider();
        memory.put("secret/" + plan.definitionId() + "/access-key", "test-ak");
        memory.put("secret/" + plan.definitionId() + "/secret-key", "test-sk");
        var secrets = CredentialResolver.phase0(memory);

        var query = run("resourceQuery", plan, variables, secrets).get("canonical.out");
        check(plan, "canonical query", "size=20&start=0", query);
        var mutation = variables.beginLocal();
        mutation.set(VariableScope.EXECUTION, "canonicalQuery", text("size=20&start=0"));
        mutation.set(VariableScope.EXECUTION, "nonce", text("1"));
        mutation.set(VariableScope.EXECUTION, "timestamp", text("1000"));
        if (post) {
            var digest = run("bodyContentMd5", plan, variables, secrets).get("hasher.out");
            check(plan, "body digest", "jiion4rNY0nKP5xj4NxZ2w==", digest);
            mutation.set(VariableScope.EXECUTION, "contentMd5", text("jiion4rNY0nKP5xj4NxZ2w=="));
        }
        variables.commit(mutation, StepOutcomeType.SUCCESS);

        var signing = run("stringToSignHmac", plan, variables, secrets);
        String envelope = (post ? "POST\n*/*\njiion4rNY0nKP5xj4NxZ2w==\napplication/json;charset=UTF-8"
                : "GET\n*/*\napplication/text;charset=UTF-8")
                + "\nX-Ca-Key:test-ak\nX-Ca-Nonce:1\nX-Ca-Timestamp:1000\n/artemis/api/demo?size=20&start=0";
        check(plan, "string to sign", envelope, signing.get("envelope.out"));
        check(plan, "signature", post ? "3Cct0Tx+S72OvWBlot3ziFhqIoCmaqQM75kvVHUEI0U="
                : "8vM5Z2n43HSpDRpHRbKJNQVgHbgWP9E+1ocZIzjhE0o=", signing.get("hmac.out"));
    }

    private static Map<String, DataValue> run(String pipeline, ExecutionPlan plan,
                                               DefaultVariableRuntime variables, CredentialResolver secrets) {
        return PipelineExecutor.execute(plan.pipelines().get(pipeline), plan, variables,
                Optional.empty(), secrets, new SecretSinkPolicy());
    }

    private static DataValue.StringValue text(String value) {
        return new DataValue.StringValue(value);
    }

    private static void check(ExecutionPlan plan, String checkpoint, String expected, DataValue actual) {
        String value = switch (actual) {
            case DataValue.BytesValue(var bytes) -> new String(bytes, UTF_8);
            case DataValue.StringValue(var string) -> string;
            case null, default -> null;
        };
        if (!expected.equals(value)) {
            throw new AssertionError(plan.definitionId() + ": " + checkpoint + " mismatch");
        }
    }
}
