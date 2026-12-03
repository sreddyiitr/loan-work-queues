package com.loanqueues.orchestrator.rules;

import java.math.BigDecimal;
import java.util.List;

/** A parsed rule definition. Built only by {@link PredicateParser}, which guarantees operand types. */
public sealed interface Predicate {

    boolean test(ApplicationFacts facts);

    record All(List<Predicate> children) implements Predicate {
        @Override
        public boolean test(ApplicationFacts facts) {
            return children.stream().allMatch(c -> c.test(facts));
        }
    }

    record Any(List<Predicate> children) implements Predicate {
        @Override
        public boolean test(ApplicationFacts facts) {
            return children.stream().anyMatch(c -> c.test(facts));
        }
    }

    /** A missing fact satisfies only NEQ. */
    record Condition(Field field, Operator op, Object value) implements Predicate {
        @Override
        public boolean test(ApplicationFacts facts) {
            Object actual = field.read(facts);
            if (actual == null) {
                return op == Operator.NEQ;
            }
            return switch (op) {
                case EQ -> same(actual);
                case NEQ -> !same(actual);
                case IN -> ((List<?>) value).contains(actual);
                case GT -> compare(actual) > 0;
                case GTE -> compare(actual) >= 0;
                case LT -> compare(actual) < 0;
                case LTE -> compare(actual) <= 0;
                case CONTAINS -> ((List<?>) actual).contains(value);
                case IS_EMPTY -> ((List<?>) actual).isEmpty();
            };
        }

        private boolean same(Object actual) {
            return actual instanceof BigDecimal ? compare(actual) == 0 : actual.equals(value);
        }

        private int compare(Object actual) {
            return ((BigDecimal) actual).compareTo((BigDecimal) value);
        }
    }
}
