package io.testloom.pipeline;

import org.springframework.stereotype.Component;

/** One more writing pass aimed only at the coverage items the server found uncovered. */
@Component
public class GapFillStage implements Stage {

    private final TestWriter writer;

    public GapFillStage(TestWriter writer) {
        this.writer = writer;
    }

    @Override
    public StageName name() {
        return StageName.GAP_FILL;
    }

    @Override
    public String run(Context ctx) {
        TestWriter.Pass pass = writer.pass(ctx);
        if (pass.gaps() == 0) {
            return "No gaps: every coverage item has a test";
        }
        return pass.written() + " test cases fill " + (pass.gaps() - pass.left()) + " of " + pass.gaps() + " gaps"
            + (pass.left() > 0 ? "; " + pass.left() + " still uncovered, see the Coverage tab" : "");
    }
}
