import type { ReactNode } from "react";
import { BrandLogo } from "@/shared/brand-logo/BrandLogo";
import styles from "./AccessLayout.module.css";

// Posições das cinco pegadas da trilha decorativa, como no desenho.
const TRAIL = [
  { x: 20, y: 70 },
  { x: 80, y: 52 },
  { x: 140, y: 62 },
  { x: 200, y: 40 },
  { x: 262, y: 46 },
];

/** Telas de acesso: painel da marca ao lado do formulário, em uma coluna nas telas estreitas. */
export function AccessLayout({ children }: { children: ReactNode }) {
  return (
    <div className={styles.layout}>
      <div className={styles.brandPanel}>
        <div className={styles.brand}>
          <BrandLogo size={44} />
          <span>Pequenos Passos</span>
        </div>
        <p className={styles.slogan}>Um passo de cada vez, todos os dias.</p>
        <svg className={styles.trail} width="320" height="90" viewBox="0 0 320 90" aria-hidden="true" focusable="false">
          {TRAIL.map((step, index) => (
            <g
              key={step.x}
              className={index === TRAIL.length - 1 ? `${styles.footprint} ${styles.highlight}` : styles.footprint}
              transform={`translate(${step.x} ${step.y}) rotate(70)`}
            >
              <ellipse rx="6" ry="10" />
              <circle cx="-4" cy="-14" r="2.2" />
              <circle cx="1" cy="-15.5" r="2" />
              <circle cx="5" cy="-14" r="1.7" />
            </g>
          ))}
        </svg>
      </div>
      <main className={styles.formColumn}>
        <div className={styles.formArea}>{children}</div>
      </main>
    </div>
  );
}
