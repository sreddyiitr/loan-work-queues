import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { expect, test } from 'vitest';
import { newCondition, print, type Definition, type Node } from './predicate';
import { RuleBuilder } from './RuleBuilder';

let current: Definition;

function Editor() {
  const [node, setNode] = useState<Node>(newCondition());
  current = print(node);
  return <RuleBuilder node={node} onChange={setNode} />;
}

const click = (name: string) => userEvent.click(screen.getByRole('button', { name }));
const choose = (label: string, option: string) => userEvent.selectOptions(screen.getByLabelText(label), option);
const type = (label: string, text: string) => userEvent.type(screen.getByLabelText(label), text);
const options = (label: string) => [...screen.getByLabelText(label).children].map((option) => option.textContent);

test('builds nested groups', async () => {
  render(<Editor />);
  await type('Value 1', 'FUNDING');
  await click('Put 1 in a group');
  await click('Add group to 1');
  await choose('Field 1.2.1', 'loanAmount');
  await choose('Operator 1.2.1', 'GT');
  await type('Value 1.2.1', '50000.5');
  await click('Add condition to 1.2');
  await choose('Field 1.2.2', 'openTasks');
  await choose('Operator 1.2.2', 'IS_EMPTY');
  expect(current).toEqual({
    all: [
      { field: 'appStatus', op: 'EQ', value: 'FUNDING' },
      { any: [{ field: 'loanAmount', op: 'GT', value: 50000.5 }, { field: 'openTasks', op: 'IS_EMPTY' }] },
    ],
  });

  await click('Remove 1.2.1');
  await click('Ungroup 1.2');
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Match' }), 'any');
  expect(current).toEqual({
    any: [{ field: 'appStatus', op: 'EQ', value: 'FUNDING' }, { field: 'openTasks', op: 'IS_EMPTY' }],
  });
  await click('Remove 1.2');
  expect(screen.queryByRole('button', { name: 'Remove 1.1' })).not.toBeInTheDocument(); // would be empty
  await click('Add group to 1');
  await click('Remove 1.2');
  await click('Ungroup 1');
  expect(current).toEqual({ field: 'appStatus', op: 'EQ', value: 'FUNDING' });
});

test('offers only operators the field supports, and several values for IN', async () => {
  render(<Editor />);
  expect(options('Operator 1')).toEqual(['EQ', 'NEQ', 'IN']);
  await choose('Operator 1', 'IN');
  await type('Value 1, 1', 'FUNDING');
  await click('Add value to 1');
  await type('Value 1, 2', 'APPROVED');
  expect(current).toEqual({ field: 'appStatus', op: 'IN', value: ['FUNDING', 'APPROVED'] });
  await click('Remove value 1, 1');
  await click('Add value to 1');
  await choose('Operator 1', 'NEQ');
  expect(current).toEqual({ field: 'appStatus', op: 'NEQ', value: 'APPROVED' });

  await choose('Field 1', 'loanAmount');
  expect(options('Operator 1')).toEqual(['EQ', 'NEQ', 'GT', 'GTE', 'LT', 'LTE']);
  await choose('Field 1', 'openTasks');
  expect(options('Operator 1')).toEqual(['CONTAINS', 'IS_EMPTY']);
  await choose('Operator 1', 'IS_EMPTY');
  await choose('Operator 1', 'CONTAINS');
  expect(current).toEqual({ field: 'openTasks', op: 'CONTAINS', value: '' });
});
