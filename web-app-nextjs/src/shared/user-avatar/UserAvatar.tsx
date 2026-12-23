import { initialsOf } from "../initials";
import styles from "./UserAvatar.module.css";

/** Avatar decorativo com as iniciais; quem usa fornece o nome acessível. */
export function UserAvatar({ name, className }: { name: string | null; className?: string }) {
  const initials = initialsOf(name);
  return (
    <span className={className ? `${styles.avatar} ${className}` : styles.avatar} aria-hidden="true">
      {initials || (
        <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
          <circle cx="12" cy="8" r="4" />
          <path d="M4 21c1-4 4-6 8-6s7 2 8 6" />
        </svg>
      )}
    </span>
  );
}
