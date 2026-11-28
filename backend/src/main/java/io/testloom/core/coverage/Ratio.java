package io.testloom.core.coverage;

public record Ratio(int covered, int total) {

    /** Whole percent, rounded down so 99.6% never shows as 100%. An empty set counts as 0%. */
    public int percent() {
        return total == 0 ? 0 : covered * 100 / total;
    }
}
