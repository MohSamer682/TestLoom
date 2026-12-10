package io.testloom.pipeline;

import org.springframework.stereotype.Component;

@Component
public class WriteStage implements Stage {

    private final TestWriter writer;

    public WriteStage(TestWriter writer) {
        this.writer = writer;
    }

    @Override
    public StageName name() {
        return StageName.WRITE;
    }

    @Override
    public String run(Context ctx) {
        TestWriter.Pass pass = writer.pass(ctx);
        if (pass.gaps() == 0) {
            return "Every coverage item already has a test";
        }
        return pass.written() + " test cases written" + (pass.left() > 0 ? "; " + pass.left() + " coverage items left for gap-fill" : "");
    }
}
