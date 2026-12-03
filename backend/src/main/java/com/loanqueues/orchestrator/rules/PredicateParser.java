package com.loanqueues.orchestrator.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Parses and validates rule JSON: {"all":[...]}, {"any":[...]} or {"field":..,"op":..,"value":..}.
 * Unknown keys are rejected so a typo cannot silently change what a rule means.
 */
public final class PredicateParser {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private PredicateParser() {}

    public static Predicate parse(String json) {
        try {
            return parse(MAPPER.readTree(json));
        } catch (JacksonException e) {
            throw new InvalidRuleException("Rule is not valid JSON");
        }
    }

    public static Predicate parse(JsonNode node) {
        if (!node.isObject()) {
            throw new InvalidRuleException("Expected an object but found: " + node);
        }
        Set<String> keys = new TreeSet<>(node.propertyNames());
        if (keys.equals(Set.of("all"))) {
            return new Predicate.All(children(node.get("all")));
        }
        if (keys.equals(Set.of("any"))) {
            return new Predicate.Any(children(node.get("any")));
        }
        return condition(node, keys);
    }

    private static List<Predicate> children(JsonNode array) {
        if (!array.isArray() || array.isEmpty()) {
            throw new InvalidRuleException("'all' and 'any' need a non-empty array");
        }
        List<Predicate> result = new ArrayList<>();
        for (JsonNode child : array) {
            result.add(parse(child));
        }
        return List.copyOf(result);
    }

    private static Predicate condition(JsonNode node, Set<String> keys) {
        Field field = Field.fromJson(text(node, "field"))
                .orElseThrow(() -> new InvalidRuleException("Unknown field: " + node.get("field")));
        Operator op = operator(text(node, "op"));
        if (!field.supports(op)) {
            throw new InvalidRuleException(op + " is not supported for " + node.get("field"));
        }
        Set<String> expected = op == Operator.IS_EMPTY ? Set.of("field", "op") : Set.of("field", "op", "value");
        if (!keys.equals(expected)) {
            throw new InvalidRuleException(op + " needs exactly the keys " + new TreeSet<>(expected));
        }
        return new Predicate.Condition(field, op, value(field, op, node.get("value")));
    }

    private static Object value(Field field, Operator op, JsonNode value) {
        if (op == Operator.IS_EMPTY) {
            return null;
        }
        if (field == Field.LOAN_AMOUNT) {
            if (!value.isNumber()) {
                throw new InvalidRuleException("loanAmount needs a number");
            }
            return value.decimalValue();
        }
        if (op != Operator.IN) {
            return string(value);
        }
        if (!value.isArray() || value.isEmpty()) {
            throw new InvalidRuleException("IN needs a non-empty array");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : value) {
            values.add(string(item));
        }
        return List.copyOf(values);
    }

    private static String text(JsonNode node, String key) {
        if (!node.has(key)) {
            throw new InvalidRuleException("Missing '" + key + "' in " + node);
        }
        return string(node.get(key));
    }

    private static String string(JsonNode node) {
        if (!node.isString()) {
            throw new InvalidRuleException("Expected a string but found: " + node);
        }
        return node.stringValue();
    }

    private static Operator operator(String name) {
        try {
            return Operator.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new InvalidRuleException("Unknown operator: " + name);
        }
    }
}
