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
        var todo = writer.uncovered(ctx.projectId());
        if (todo.isEmpty()) {
            return "Every coverage item already has a test";
        }
        int n = writer.write(ctx, todo);
        int left = writer.uncovered(ctx.projectId()).size();
        return n + " test cases written" + (left > 0 ? "; " + left + " coverage items left for gap-fill" : "");
    }
}
