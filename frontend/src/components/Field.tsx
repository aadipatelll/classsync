import { useId, type InputHTMLAttributes } from "react";

interface Props extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  name: string;
  hint?: string;
  errors: { field: string; message: string }[];
}

/** An input with its label, hint and the server's message for that field, linked for screen readers. */
export function Field({ label, hint, errors, name, ...input }: Props) {
  const id = useId();
  const error = errors.find((e) => e.field === name)?.message;
  const note = error ? `${label} ${error}` : hint;
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <input
        id={id}
        name={name}
        aria-invalid={error ? true : undefined}
        aria-describedby={note ? `${id}-note` : undefined}
        {...input}
      />
      {note && (
        <small id={`${id}-note`} className={error ? "field-error" : undefined}>
          {note}
        </small>
      )}
    </div>
  );
}
