package io.testloom.pipeline;

/** A stage that cannot finish. The message is shown to the tester as the run's error. */
public class StageException extends RuntimeException {
    public StageException(String message) {
        super(message);
    }
}
