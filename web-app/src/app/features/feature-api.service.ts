import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, Subject, tap } from 'rxjs';

export interface Habit {
  id: string; name: string; description?: string; category?: string; unit?: string;
  goal?: number; frequency: 'DAILY' | 'SELECTED_DAYS'; daysOfWeek: number[];
  context?: string; preferredTime?: string; startDate: string; archivedAt?: string | null;
}
export interface HabitLog {
  id: string; habitId: string; date: string; status: 'DONE' | 'PARTIALLY_DONE' | 'NOT_DONE';
  quantity?: number; durationMinutes?: number; observation?: string; occurredAt?: string;
}
export type LogWrite = Omit<HabitLog, 'habitId'> & { timezone: string };
export interface DayReport { date: string; statuses: Array<'DONE'|'PARTIALLY_DONE'|'NOT_DONE'|'NO_RECORD'>; }
export interface HabitReport {
  id: string; name: string; frequency: Habit['frequency']; daysOfWeek: number[]; archived: boolean; days: DayReport[];
}
export interface PlanInfo { plan: 'FREE'|'PREMIUM'; limits: Record<string, number>; usage: { activeHabits: number; dailyLogs: number }; }
export interface Subscription { status: string; periodEndAt?: string; cancelAtPeriodEnd?: boolean; paymentSimulated: boolean; hiddenHabitCount: number; removalAt?: string; paymentNotice?: string; }
export interface ActiveHabitChoice { pending: boolean; removalAt?: string; candidates: Array<{ id: string; name: string; category?: string; lastLogDate?: string; removalScheduledAt?: string }> }
export interface Profile { id: string; email: string; displayName: string; timezone: string; plan?: string; }
export interface ExportRequest { id: string; status: 'PENDING' | 'READY' | 'FAILED'; expiresAt?: string; }

@Injectable({ providedIn: 'root' })
export class FeatureApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1';
  private readonly accountChanges = new Subject<void>();
  /** Emite depois de uma alteração bem-sucedida de perfil ou plano. */
  readonly accountChanged = this.accountChanges.asObservable();

  /** Para quando uma recusa revela que o plano mudou em outro lugar. */
  refreshAccount(): void { this.accountChanges.next(); }

  private notifyAccountChange<T>(request: Observable<T>): Observable<T> {
    return request.pipe(tap(() => this.accountChanges.next()));
  }

  habits(): Observable<Habit[]> { return this.http.get<Habit[]>(`${this.base}/habits`); }
  saveHabit(habit: Partial<Habit>): Observable<Habit> {
    return habit.id ? this.http.put<Habit>(`${this.base}/habits/${habit.id}`, habit) : this.http.post<Habit>(`${this.base}/habits`, habit);
  }
  archiveHabit(id: string): Observable<Habit> { return this.http.post<Habit>(`${this.base}/habits/${id}/archive`, {}); }
  unarchiveHabit(id: string): Observable<Habit> { return this.http.post<Habit>(`${this.base}/habits/${id}/unarchive`, {}); }
  deleteHabit(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/habits/${id}`); }
  logs(id: string, from: string, to: string): Observable<HabitLog[]> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.get<HabitLog[]>(`${this.base}/habits/${id}/logs`, { params });
  }
  /** Cria ou substitui o registro `log.id`. Campos opcionais omitidos são apagados pela API. */
  saveLog(habitId: string, log: LogWrite): Observable<HabitLog> {
    const { id, ...body } = log;
    return this.http.put<HabitLog>(`${this.base}/habits/${habitId}/logs/${id}`, { ...body, source: 'WEB' });
  }
  deleteLog(habitId: string, logId: string): Observable<void> { return this.http.delete<void>(`${this.base}/habits/${habitId}/logs/${logId}`); }
  report(from: string, to: string): Observable<{ from: string; to: string; habits: HabitReport[] }> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.get<{ from: string; to: string; habits: HabitReport[] }>(`${this.base}/reports/daily`, { params });
  }
  plan(): Observable<PlanInfo> { return this.http.get<PlanInfo>(`${this.base}/me/plan`); }
  subscription(): Observable<Subscription> { return this.http.get<Subscription>(`${this.base}/me/subscription`); }
  subscribe(): Observable<Subscription> { return this.notifyAccountChange(this.http.post<Subscription>(`${this.base}/me/subscription`, {})); }
  cancelSubscription(): Observable<Subscription> { return this.notifyAccountChange(this.http.post<Subscription>(`${this.base}/me/subscription/cancel`, {})); }
  resumeSubscription(): Observable<Subscription> { return this.notifyAccountChange(this.http.post<Subscription>(`${this.base}/me/subscription/resume`, {})); }
  activeHabitChoice(): Observable<ActiveHabitChoice> { return this.http.get<ActiveHabitChoice>(`${this.base}/me/active-habit`); }
  chooseHabit(habitId: string): Observable<void> { return this.notifyAccountChange(this.http.post<void>(`${this.base}/me/active-habit`, { habitId })); }
  profile(): Observable<Profile> { return this.http.get<Profile>(`${this.base}/me`); }
  updateProfile(displayName: string, timezone: string): Observable<Profile> { return this.notifyAccountChange(this.http.put<Profile>(`${this.base}/me`, { displayName, timezone })); }
  changePassword(currentPassword: string, newPassword: string): Observable<void> { return this.http.put<void>(`${this.base}/me/password`, { currentPassword, newPassword }); }
  requestPasswordReset(email: string): Observable<void> { return this.http.post<void>(`${this.base}/auth/password-resets`, { email }); }
  confirmPasswordReset(email: string, code: string, newPassword: string): Observable<void> { return this.http.post<void>(`${this.base}/auth/password-resets/confirm`, { email, code, newPassword }); }
  confirmEmail(email: string, code: string): Observable<void> { return this.http.post<void>(`${this.base}/auth/email-confirmations/confirm`, { email, code }); }
  /** Sempre responde 204, exista ou não uma conta pendente para o e-mail. */
  resendEmailConfirmation(email: string): Observable<void> { return this.http.post<void>(`${this.base}/auth/email-confirmations`, { email }); }
  deleteAccount(password: string): Observable<void> { return this.http.delete<void>(`${this.base}/me`, { body: { password } }); }
  requestExport(): Observable<ExportRequest> { return this.http.post<ExportRequest>(`${this.base}/me/data-requests`, {}); }
  exportStatus(id: string): Observable<ExportRequest> { return this.http.get<ExportRequest>(`${this.base}/me/data-requests/${id}`); }
  downloadExport(id: string): Observable<Blob> { return this.http.get(`${this.base}/me/data-requests/${id}/download`, { responseType: 'blob' }); }
}
