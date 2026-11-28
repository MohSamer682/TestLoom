package io.testloom.core.design;

import static io.testloom.core.model.CoverageItemKind.*;

import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.Technique;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Checks that the coverage items a model wrote for a test condition match its ISTQB technique. */
public final class TechniqueRules {

    private TechniqueRules() {
    }

    public static Set<CoverageItemKind> allowedKinds(Technique technique) {
        return switch (technique) {
            case EQUIVALENCE_PARTITIONING -> EnumSet.of(VALID_PARTITION, INVALID_PARTITION);
            case BVA_2_VALUE, BVA_3_VALUE -> EnumSet.of(BOUNDARY_VALUE);
            case DECISION_TABLE -> EnumSet.of(DECISION_RULE);
            case STATE_TRANSITION -> EnumSet.of(STATE, VALID_TRANSITION, INVALID_TRANSITION);
            case ACCEPTANCE_CRITERIA -> EnumSet.of(ACCEPTANCE_CRITERION);
            case CHECKLIST_BASED -> EnumSet.of(CHECKLIST_ITEM);
            case ERROR_GUESSING -> EnumSet.of(ERROR_GUESS);
            case EXPLORATORY -> EnumSet.of(CHARTER);
        };
    }

    public static List<String> check(Technique technique, List<CoverageItemKind> kinds) {
        List<String> errors = new ArrayList<>();
        if (kinds.isEmpty()) {
            errors.add(technique.label() + " needs at least one coverage item.");
            return errors;
        }
        Set<CoverageItemKind> allowed = allowedKinds(technique);
        kinds.stream().filter(kind -> !allowed.contains(kind)).distinct()
            .forEach(kind -> errors.add(technique.label() + " cannot have " + article(kind.label()) + " " + kind.label() + " as a coverage item."));
        switch (technique) {
            case EQUIVALENCE_PARTITIONING -> {
                atLeast(errors, technique, kinds, VALID_PARTITION, 1);
                long partitions = kinds.stream().filter(k -> k == VALID_PARTITION || k == INVALID_PARTITION).count();
                if (partitions < 2) {
                    errors.add(technique.label() + " needs at least 2 partitions; got " + partitions + ".");
                }
            }
            case BVA_2_VALUE -> atLeast(errors, technique, kinds, BOUNDARY_VALUE, 2);
            case BVA_3_VALUE -> atLeast(errors, technique, kinds, BOUNDARY_VALUE, 3);
            case DECISION_TABLE -> atLeast(errors, technique, kinds, DECISION_RULE, 2);
            case STATE_TRANSITION -> atLeast(errors, technique, kinds, VALID_TRANSITION, 1);
            default -> { }
        }
        return errors;
    }

    private static void atLeast(List<String> errors, Technique technique, List<CoverageItemKind> kinds, CoverageItemKind kind, int minimum) {
        long count = kinds.stream().filter(kind::equals).count();
        if (count < minimum) {
            String noun = minimum == 1 ? kind.label() : kind.label() + "s";
            errors.add(technique.label() + " needs at least " + minimum + " " + noun + "; got " + count + ".");
        }
    }

    private static String article(String word) {
        return "aeiou".indexOf(word.charAt(0)) >= 0 ? "an" : "a";
    }
}
