"use client";

import Link from "next/link";
import { Suspense, type ReactNode } from "react";
import { useAccountSummary } from "@/client/account/useAccountSummary";
import { BrandLogo } from "../brand-logo/BrandLogo";
import { UserAvatar } from "../user-avatar/UserAvatar";
import { CurrentNavLinks, NavLinks } from "./NavLinks";
import styles from "./AppShell.module.css";

/**
 * Moldura das telas internas, conforme a seção 5 da especificação da web:
 * barra inferior até 599 px, trilho lateral de 600 a 1.239 px e menu lateral fixo a partir de 1.240 px,
 * com o logotipo e o nome no topo e as iniciais, o nome e o plano no rodapé.
 * As faixas são decididas só por CSS (sem medir a janela em JavaScript), para não piscar na hidratação;
 * a navegação oculta numa faixa fica com `display: none` e sai da árvore de acessibilidade.
 */
export function AppShell({ children }: { children: ReactNode }) {
  const account = useAccountSummary();

  function navLinks(itemClassName: string) {
    const props = { itemClassName, activeClassName: styles.active };
    return (
      <Suspense fallback={<NavLinks pathname={null} {...props} />}>
        <CurrentNavLinks {...props} />
      </Suspense>
    );
  }

  return (
    <div className={styles.frame}>
      <div className={styles.sideNav}>
        <Link className={styles.brand} href="/hoje" aria-label="Pequenos Passos, início">
          <BrandLogo />
          <span className={styles.brandName}>Pequenos Passos</span>
        </Link>
        <nav className={styles.navList} aria-label="Navegação principal">
          {navLinks(styles.navItem)}
        </nav>
        <div className={styles.account}>
          <UserAvatar name={account.name} />
          <div className={styles.accountText}>
            <p className={styles.accountName} title={account.nameLabel}>
              {account.nameLabel}
            </p>
            <p className={styles.accountPlan}>{account.planLabel}</p>
          </div>
        </div>
      </div>
      <div className={styles.mainArea}>
        <header className={styles.mobileHeader}>
          <Link className={styles.brand} href="/hoje" aria-label="Pequenos Passos, início">
            <BrandLogo size={34} />
            <span>Pequenos Passos</span>
          </Link>
          <Link className={styles.avatarLink} href="/mais" aria-label="Abrir sua conta em Mais">
            <UserAvatar name={account.name} className={styles.mobileAvatar} />
          </Link>
        </header>
        <main className={styles.pageContent}>{children}</main>
        <nav className={styles.bottomNav} aria-label="Navegação principal">
          {navLinks(styles.bottomNavItem)}
        </nav>
      </div>
    </div>
  );
}
