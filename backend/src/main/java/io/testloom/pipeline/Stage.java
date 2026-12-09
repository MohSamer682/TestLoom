package io.testloom.pipeline;

import io.testloom.core.model.Framework;
import io.testloom.llm.LlmClient;
import java.util.UUID;
import java.util.function.Consumer;

/** One step of a run. It returns a one-line summary for the tester, or throws StageException. */
public interface Stage {

    StageName name();

    String run(Context context);

    /** Refuses the run before it starts when the project is not ready for this stage. */
    default void check(UUID projectId) {
    }

    record Context(UUID projectId, LlmClient llm, Framework framework, boolean replace, Consumer<String> progress) {
    }
}
