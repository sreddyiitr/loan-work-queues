export function ErrorMessage({ text }: { text?: string }) {
  return text ? (
    <p role="alert" className="qa-error">
      {text}
    </p>
  ) : null;
}
