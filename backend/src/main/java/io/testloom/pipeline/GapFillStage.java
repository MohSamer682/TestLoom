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
        var gaps = writer.uncovered(ctx.projectId());
        if (gaps.isEmpty()) {
            return "No gaps: every coverage item has a test";
        }
        int n = writer.write(ctx, gaps);
        int left = writer.uncovered(ctx.projectId()).size();
        return n + " test cases fill " + (gaps.size() - left) + " of " + gaps.size() + " gaps"
            + (left > 0 ? "; " + left + " still uncovered, see the Coverage tab" : "");
    }
}
