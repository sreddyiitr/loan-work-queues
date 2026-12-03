import { readFileSync } from 'node:fs';
import { expect, test } from 'vitest';
import { parse, print, type Definition } from './predicate';

test('every default rule survives parsing and printing', () => {
  const sql = readFileSync('../backend/src/main/resources/db/migration/V2__default_queues_and_rules.sql', 'utf8');
  const definitions = [...sql.matchAll(/'(\{"(?:field|all|any)".*\})'\)/g)].map((match) => JSON.parse(match[1]!));
  expect(definitions).toHaveLength(15);
  for (const definition of definitions) {
    expect(print(parse(definition))).toEqual(definition);
  }
});

test('all other shapes survive too', () => {
  const definition: Definition = {
    any: [
      { field: 'state', op: 'IN', value: ['TX', 'a, b', ' CA '] },
      { all: [{ field: 'loanAmount', op: 'GTE', value: 50000.5 }, { field: 'loanAmount', op: 'LT', value: 0 }] },
      { field: 'openTasks', op: 'IS_EMPTY' },
    ],
  };
  expect(print(parse(definition))).toEqual(definition);
});

test('a number that was not entered is not sent as 0', () => {
  expect(print({ kind: 'condition', field: 'loanAmount', op: 'GT', values: [''] })).toEqual({
    field: 'loanAmount', op: 'GT', value: '',
  });
});
