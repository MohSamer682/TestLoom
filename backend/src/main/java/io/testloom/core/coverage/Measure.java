package io.testloom.core.coverage;

/** One coverage measure of a technique, for example "Boundary values: 5 of 6". */
public record Measure(String label, int covered, int total) {
}
