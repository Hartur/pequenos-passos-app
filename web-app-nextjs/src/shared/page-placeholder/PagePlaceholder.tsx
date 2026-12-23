import styles from "./PagePlaceholder.module.css";

/** Tela ainda não portada do Angular (fase F5b do plano). */
export function PagePlaceholder({ title }: { title: string }) {
  return (
    <section aria-labelledby="page-title">
      <div className={styles.heading}>
        <h1 id="page-title">{title}</h1>
      </div>
      <p className={styles.notice}>Esta tela ainda está em construção.</p>
    </section>
  );
}
