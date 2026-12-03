import { useState } from 'react';
import type { Queue, Rule, RuleInput } from '../api/types';
import { useLoad } from '../api/useLoad';
import { useApp } from '../app/context';
import { ErrorMessage } from '../shared/ErrorMessage';
import { Loaded } from '../shared/Loaded';
import { useAction } from '../shared/useAction';
import { RuleForm } from './RuleForm';
import { Simulator } from './Simulator';

export function Rules() {
  const { user } = useApp();
  const rules = useLoad<Rule[]>('/rules');
  const queues = useLoad<Queue[]>('/queues');
  const [open, setOpen] = useState<{ rule?: Rule }>();

  return (
    <>
      <button type="button" disabled={!user} onClick={() => setOpen({})}>
        New rule
      </button>
      {open ? (
        <Loaded data={queues.data} error={queues.error} empty="Create a queue first.">
          {(list) => (
            <RuleForm
              key={open.rule?.id ?? 'new'}
              rule={open.rule}
              queues={list}
              onDone={async () => {
                await rules.reload();
                setOpen(undefined);
              }}
              onClose={() => setOpen(undefined)}
            />
          )}
        </Loaded>
      ) : (
        <Simulator />
      )}
      <Loaded data={rules.data} error={rules.error} empty="No rules">
        {(list) => (
          <table className="qa-table">
            <thead>
              <tr>
                <th>Order</th>
                <th>Rule</th>
                <th>Target</th>
                <th>Active</th>
                <th>Changed by</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {list.map((rule) => (
                <RuleRow
                  key={rule.id}
                  rule={rule}
                  isOpen={open?.rule?.id === rule.id}
                  onOpen={() => setOpen({ rule })}
                  onChanged={rules.reload}
                />
              ))}
            </tbody>
          </table>
        )}
      </Loaded>
    </>
  );
}

interface RowProps {
  rule: Rule;
  isOpen: boolean;
  onOpen: () => void;
  onChanged: () => Promise<void>;
}

function RuleRow({ rule, isOpen, onOpen, onChanged }: RowProps) {
  const { api, user } = useApp();
  const switching = useAction();

  function toggle() {
    const { name, evaluationOrder, queueId, effectiveStartAt, effectiveEndAt, definition } = rule;
    const input: RuleInput = {
      name, evaluationOrder, queueId, active: !rule.active, effectiveStartAt, effectiveEndAt, definition,
    };
    void switching.run(async () => {
      await api.send('PUT', `/rules/${rule.id}`, input);
      await onChanged();
    });
  }

  return (
    <tr>
      <td>{rule.evaluationOrder}</td>
      <th scope="row">
        {rule.name} {rule.isProtected && <span className="qa-badge">Protected</span>}{' '}
        {rule.isLocked && <span className="qa-badge">Locked</span>}
      </th>
      <td>{rule.queueName ?? 'Closes the application'}</td>
      <td>{rule.active ? 'Yes' : 'No'}</td>
      <td>{rule.updatedBy}</td>
      <td>
        <button type="button" aria-label={`Open ${rule.name}`} onClick={onOpen}>
          Open
        </button>{' '}
        {/* Not while the form is open: saving it would switch the rule back */}
        <button
          type="button"
          aria-label={`Switch ${rule.active ? 'off' : 'on'} ${rule.name}`}
          disabled={!user || rule.isLocked || isOpen || switching.busy}
          onClick={toggle}
        >
          Switch {rule.active ? 'off' : 'on'}
        </button>
        <ErrorMessage text={switching.error} />
      </td>
    </tr>
  );
}
