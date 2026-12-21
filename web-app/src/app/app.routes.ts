import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth-guard';
import { activeHabitChoiceGuard } from './core/auth/active-habit-choice.guard';

// Telas de acesso e a escolha obrigatória de hábito não mostram a navegação.
const chromeless = { hideNavigation: true };
// As telas de acesso também dispensam a largura máxima e as margens do conteúdo.
const access = { ...chromeless, fullBleed: true };

export const routes: Routes = [
  { path: 'entrar', data: access, loadComponent: () => import('./features/auth/login/login').then(m => m.Login) },
  { path: 'cadastro', data: access, loadComponent: () => import('./features/auth/register/register').then(m => m.Register) },
  { path: 'confirmar-email', data: access, loadComponent: () => import('./features/auth/email-confirmation/email-confirmation').then(m => m.EmailConfirmation) },
  { path: 'recuperar-senha', data: access, loadComponent: () => import('./features/auth/password-reset-request/password-reset-request').then(m => m.PasswordResetRequest) },
  { path: 'redefinir-senha', data: access, loadComponent: () => import('./features/auth/password-reset/password-reset').then(m => m.PasswordReset) },
  // Pública e sem guard: quem já tem conta também pode reler os termos. Aberta em nova aba pelo cadastro.
  { path: 'termos', data: access, loadComponent: () => import('./features/legal/terms-page/terms-page').then(m => m.TermsPage) },
  { path: 'escolher-habito', data: chromeless, loadComponent: () => import('./features/subscription/active-habit-page/active-habit-page').then(m => m.ActiveHabitPage), canActivate: [authGuard] },
  { path: 'hoje', loadComponent: () => import('./features/today/today-page/today-page').then(m => m.TodayPage), canActivate: [authGuard, activeHabitChoiceGuard] },
  { path: 'habitos', loadComponent: () => import('./features/habits/habits-page/habits-page').then(m => m.HabitsPage), canActivate: [authGuard, activeHabitChoiceGuard] },
  { path: 'habitos/:id', loadComponent: () => import('./features/habits/habit-detail-page/habit-detail-page').then(m => m.HabitDetailPage), canActivate: [authGuard, activeHabitChoiceGuard] },
  { path: 'registros', loadComponent: () => import('./features/records/records-page/records-page').then(m => m.RecordsPage), canActivate: [authGuard, activeHabitChoiceGuard] },
  // Sem o guard de escolha: não mostram hábitos, e a pessoa precisa poder assinar, pedir os dados e sair.
  { path: 'mais', loadComponent: () => import('./features/more/more-page/more-page').then(m => m.MorePage), canActivate: [authGuard] },
  { path: 'assinatura', loadComponent: () => import('./features/subscription/subscription-page/subscription-page').then(m => m.SubscriptionPage), canActivate: [authGuard] },
  { path: '', pathMatch: 'full', redirectTo: 'hoje' },
  { path: '**', redirectTo: 'hoje' },
];
