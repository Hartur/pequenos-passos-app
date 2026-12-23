import type { RecordState } from "../records/record-state";

/** Uma forma por estado, para não depender só de cor. Decorativo: o texto vem ao lado. */
export function LogStatusIcon({ state, className, size = 14 }: { state: RecordState; className?: string; size?: number }) {
  return (
    <svg
      className={className}
      data-state={state}
      viewBox="0 0 24 24"
      width={size}
      height={size}
      aria-hidden="true"
      focusable="false"
      fill="none"
      stroke="currentColor"
      strokeWidth={2.6}
      strokeLinecap="round"
      strokeLinejoin="round"
      style={{ flexShrink: 0 }}
    >
      {state === "done" && <path d="M5 12.5l4.5 4.5L19 7.5" />}
      {state === "partial" && (
        <>
          <circle cx="12" cy="12" r="8" />
          <path d="M12 4a8 8 0 0 0 0 16z" fill="currentColor" />
        </>
      )}
      {state === "not-done" && <path d="M7 7l10 10M17 7L7 17" />}
      {state === "none" && <path d="M7 12h10" />}
    </svg>
  );
}
