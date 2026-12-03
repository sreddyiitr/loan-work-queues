interface Props {
  legend: string;
  options: string[];
  selected: string[];
  onChange: (selected: string[]) => void;
}

export function CheckboxList({ legend, options, selected, onChange }: Props) {
  return (
    <fieldset>
      <legend>{legend}</legend>
      {options.map((option) => (
        <label key={option} className="qa-check">
          <input
            type="checkbox"
            checked={selected.includes(option)}
            onChange={(e) =>
              onChange(e.target.checked ? [...selected, option] : selected.filter((other) => other !== option))
            }
          />
          {option}
        </label>
      ))}
    </fieldset>
  );
}
