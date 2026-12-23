import styles from "./PasswordToggle.module.css";

/**
 * Botão "Mostrar"/"Ocultar" de um campo de senha. Campos que devem mudar juntos (senha e confirmação)
 * compartilham o mesmo estado e listam seus ids em `controls`.
 */
export function PasswordToggle({
  visible,
  onToggle,
  controls,
  label = "senha",
  className,
}: {
  visible: boolean;
  onToggle: () => void;
  /** Ids dos campos controlados, separados por espaço. */
  controls: string;
  /** Complemento do nome acessível: "senha" ou "senhas". */
  label?: string;
  className?: string;
}) {
  return (
    <button
      type="button"
      className={className ? `${styles.toggle} ${className}` : styles.toggle}
      aria-controls={controls}
      aria-label={`${visible ? "Ocultar" : "Mostrar"} ${label}`}
      onClick={onToggle}
    >
      {visible ? "Ocultar" : "Mostrar"}
    </button>
  );
}
