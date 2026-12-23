import styles from "./BrandLogo.module.css";

/** Logotipo de duas pegadas do desenho. Decorativo: o nome acompanha em texto ou rótulo. */
export function BrandLogo({ size = 36 }: { size?: number }) {
  return (
    <svg className={styles.logo} width={size} height={size} viewBox="0 0 100 100" aria-hidden="true" focusable="false">
      <rect className={styles.background} width="100" height="100" rx="24" />
      <g className={styles.step} transform="translate(36 66) rotate(-14)">
        <ellipse rx="8" ry="13" />
        <circle cx="-5" cy="-18" r="3" />
        <circle cx="1" cy="-20" r="2.6" />
        <circle cx="6" cy="-18" r="2.2" />
      </g>
      <g className={styles.nextStep} transform="translate(64 40) rotate(14)">
        <ellipse rx="8" ry="13" />
        <circle cx="-6" cy="-18" r="2.2" />
        <circle cx="-1" cy="-20" r="2.6" />
        <circle cx="5" cy="-18" r="3" />
      </g>
    </svg>
  );
}
