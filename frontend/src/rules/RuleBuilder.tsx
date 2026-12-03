import {
  FIELDS,
  isNumeric,
  newCondition,
  removeAt,
  replaceAt,
  withField,
  withOperator,
  type Condition,
  type Group,
  type Node,
} from './predicate';

interface Props<T> {
  node: T;
  onChange: (node: Node) => void;
  /** Missing where removing would leave an empty group, which the backend refuses. */
  onRemove?: () => void;
  /** Position such as "1.2", so that every control has its own name. */
  position?: string;
}

/** Edits a tree of AND/OR groups and conditions. */
export function RuleBuilder({ node, position = '1', ...rest }: Props<Node>) {
  return node.kind === 'condition' ? (
    <ConditionEditor node={node} position={position} {...rest} />
  ) : (
    <GroupEditor node={node} position={position} {...rest} />
  );
}

function GroupEditor({ node, onChange, onRemove, position }: Props<Group>) {
  const { children } = node;
  const only = children.length === 1 ? children[0] : undefined;
  const add = (child: Node) => onChange({ ...node, children: [...children, child] });
  return (
    <fieldset className="qa-group">
      <legend>Group {position}</legend>
      <label>
        Match{' '}
        <select value={node.kind} onChange={(e) => onChange({ ...node, kind: e.target.value as Group['kind'] })}>
          <option value="all">all (AND)</option>
          <option value="any">any (OR)</option>
        </select>
      </label>
      {children.map((child, i) => (
        <RuleBuilder
          key={i}
          node={child}
          position={`${position}.${i + 1}`}
          onChange={(changed) => onChange({ ...node, children: replaceAt(children, i, changed) })}
          onRemove={only ? undefined : () => onChange({ ...node, children: removeAt(children, i) })}
        />
      ))}
      <div className="qa-buttons">
        <button type="button" onClick={() => add(newCondition())}>
          Add condition to {position}
        </button>
        <button type="button" onClick={() => add({ kind: 'any', children: [newCondition()] })}>
          Add group to {position}
        </button>
        {only && (
          <button type="button" onClick={() => onChange(only)}>
            Ungroup {position}
          </button>
        )}
        {onRemove && (
          <button type="button" onClick={onRemove}>
            Remove {position}
          </button>
        )}
      </div>
    </fieldset>
  );
}

function ConditionEditor({ node, onChange, onRemove, position }: Props<Condition>) {
  const setValues = (values: string[]) => onChange({ ...node, values });
  return (
    <fieldset className="qa-condition">
      <legend>Condition {position}</legend>
      <select
        aria-label={`Field ${position}`}
        value={node.field}
        onChange={(e) => onChange(withField(e.target.value))}
      >
        {Object.keys(FIELDS).map((field) => (
          <option key={field}>{field}</option>
        ))}
      </select>
      <select
        aria-label={`Operator ${position}`}
        value={node.op}
        onChange={(e) => onChange(withOperator(node, e.target.value))}
      >
        {FIELDS[node.field]!.map((op) => (
          <option key={op}>{op}</option>
        ))}
      </select>
      {node.values.map((value, i) => (
        <span key={i}>
          <input
            aria-label={node.op === 'IN' ? `Value ${position}, ${i + 1}` : `Value ${position}`}
            required
            type={isNumeric(node.field) ? 'number' : 'text'}
            step="any"
            value={value}
            onChange={(e) => setValues(replaceAt(node.values, i, e.target.value))}
          />
          {node.values.length > 1 && (
            <button type="button" onClick={() => setValues(removeAt(node.values, i))}>
              Remove value {position}, {i + 1}
            </button>
          )}
        </span>
      ))}
      {node.op === 'IN' && (
        <button type="button" onClick={() => setValues([...node.values, ''])}>
          Add value to {position}
        </button>
      )}
      <button type="button" onClick={() => onChange({ kind: 'all', children: [node] })}>
        Put {position} in a group
      </button>
      {onRemove && (
        <button type="button" onClick={onRemove}>
          Remove {position}
        </button>
      )}
    </fieldset>
  );
}
