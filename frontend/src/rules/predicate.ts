/** Rule conditions as the backend stores them, and as the builder edits them. No React here. */

export type Definition =
  | { all: Definition[] }
  | { any: Definition[] }
  | { field: string; op: string; value?: string | number | string[] };

export interface Group {
  kind: 'all' | 'any';
  children: Node[];
}

export interface Condition {
  kind: 'condition';
  field: string;
  op: string;
  /** Text as typed: none for IS_EMPTY, one or more for IN, otherwise one. */
  values: string[];
}

export type Node = Group | Condition;

const TEXT_OPERATORS = ['EQ', 'NEQ', 'IN'];

/** Mirrors the backend's Field enum, which has the last word. */
export const FIELDS: Record<string, string[]> = {
  state: TEXT_OPERATORS,
  appStatus: TEXT_OPERATORS,
  customerCountry: TEXT_OPERATORS,
  loanAmount: ['EQ', 'NEQ', 'GT', 'GTE', 'LT', 'LTE'],
  openTasks: ['CONTAINS', 'IS_EMPTY'],
};

export function isNumeric(field: string): boolean {
  return field === 'loanAmount';
}

export function newCondition(): Condition {
  return withField('appStatus');
}

/** Another field starts afresh, because operators and values differ. */
export function withField(field: string): Condition {
  return { kind: 'condition', field, op: FIELDS[field]![0]!, values: [''] };
}

export function withOperator(condition: Condition, op: string): Condition {
  if (op === 'IS_EMPTY') {
    return { ...condition, op, values: [] };
  }
  const values = condition.values.length === 0 ? [''] : condition.values;
  return { ...condition, op, values: op === 'IN' ? values : values.slice(0, 1) };
}

export function replaceAt<T>(list: T[], index: number, item: T): T[] {
  return list.map((old, i) => (i === index ? item : old));
}

export function removeAt<T>(list: T[], index: number): T[] {
  return list.filter((_, i) => i !== index);
}

export function parse(definition: Definition): Node {
  if ('all' in definition) {
    return { kind: 'all', children: definition.all.map(parse) };
  }
  if ('any' in definition) {
    return { kind: 'any', children: definition.any.map(parse) };
  }
  const { field, op, value } = definition;
  const values = value === undefined ? [] : Array.isArray(value) ? value : [String(value)];
  return { kind: 'condition', field, op, values };
}

export function print(node: Node): Definition {
  if (node.kind !== 'condition') {
    const children = node.children.map(print);
    return node.kind === 'all' ? { all: children } : { any: children };
  }
  const { field, op, values } = node;
  if (op === 'IS_EMPTY') {
    return { field, op };
  }
  if (op === 'IN') {
    return { field, op, value: values };
  }
  const text = values[0]!;
  // An empty number stays an empty text, which the backend refuses, rather than becoming 0
  return { field, op, value: isNumeric(field) && text !== '' ? Number(text) : text };
}
