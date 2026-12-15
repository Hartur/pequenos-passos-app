import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth-guard';
import { activeHabitChoiceGuard } from './core/auth/active-habit-choice.guard';

export const routes: Routes = [
  { path: 'entrar', loadComponent: () => import('./features/auth/login/login').then(m => m.Login) },
  { path: 'cadastro', loadComponent: () => import('./features/auth/register/register').then(m => m.Register) },
  { path: 'escolher-habito', loadComponent: () => import('./features/subscription/active-habit-page/active-habit-page').then(m => m.ActiveHabitPage), canActivate: [authGuard] },
  { path: 'hoje', loadComponent: () => import('./features/today/today-page/today-page').then(m => m.TodayPage), canActivate: [authGuard, activeHabitChoiceGuard] },
  { path: 'habitos', loadComponent: () => import('./features/habits/habits-page/habits-page').then(m => m.HabitsPage), canActivate: [authGuard, activeHabitChoiceGuard] },
  { path: 'habitos/:id', loadComponent: () => import('./features/habits/habit-detail-page/habit-detail-page').then(m => m.HabitDetailPage), canActivate: [authGuard, activeHabitChoiceGuard] },
  { path: 'registros', loadComponent: () => import('./features/records/records-page/records-page').then(m => m.RecordsPage), canActivate: [authGuard, activeHabitChoiceGuard] },
  { path: 'mais', loadComponent: () => import('./features/more/more-page/more-page').then(m => m.MorePage), canActivate: [authGuard, activeHabitChoiceGuard] },
  { path: '', pathMatch: 'full', redirectTo: 'hoje' },
  { path: '**', redirectTo: 'hoje' },
];
