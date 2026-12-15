import { DatePipe, NgIf } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { FeatureApi, PlanInfo, Profile, Subscription } from '../../feature-api.service';
import { Auth } from '../../../core/auth/auth';
import { Router } from '@angular/router';

@Component({
  selector: 'app-more-page',
  imports: [DatePipe, NgIf, FormsModule, MatButtonModule, MatCardModule, MatFormFieldModule, MatInputModule, MatProgressSpinnerModule],
  templateUrl: './more-page.html',
  styleUrl: './more-page.scss',
})
export class MorePage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  readonly profile = signal<Profile | null>(null);
  readonly plan = signal<PlanInfo | null>(null);
  readonly subscription = signal<Subscription | null>(null);
  readonly exportId = signal('');
  readonly exportState = signal('');
  readonly busy = signal(false);
  readonly message = signal('');
  displayName = ''; timezone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  ngOnInit(): void { this.load(); }
  load(): void {
    this.api.profile().subscribe({ next: profile => { this.profile.set(profile); this.displayName = profile.displayName; this.timezone = profile.timezone; }, error: () => this.message.set('Não foi possível carregar seu perfil.') });
    this.api.plan().subscribe({ next: value => this.plan.set(value), error: () => this.message.set('Não foi possível carregar as informações do plano.') });
    this.api.subscription().subscribe({ next: value => this.subscription.set(value), error: () => undefined });
  }
  saveProfile(): void { this.api.updateProfile(this.displayName.trim(), this.timezone.trim()).subscribe({ next: p => { this.profile.set(p); this.message.set('Perfil atualizado.'); }, error: () => this.message.set('Não foi possível atualizar o perfil.') }); }
  buyPremium(): void { if (!confirm('A assinatura Premium usa um pagamento simulado. Nenhuma cobrança será feita. Deseja continuar?')) return; this.api.subscribe().subscribe({ next: value => { this.subscription.set(value); this.load(); this.message.set('Premium ativado. Nenhuma cobrança foi feita.'); }, error: () => this.message.set('Não foi possível ativar o Premium.') }); }
  changeSubscription(): void { const current = this.subscription(); if (!current) return; const resume = !!current.cancelAtPeriodEnd; const question = resume ? 'Desfazer o cancelamento da assinatura?' : 'Cancelar ao fim do período já pago?'; if (!confirm(question)) return; const request = resume ? this.api.resumeSubscription() : this.api.cancelSubscription(); request.subscribe({ next: value => { this.subscription.set(value); this.message.set(resume ? 'Cancelamento desfeito.' : 'A assinatura segue ativa até o fim do período.'); }, error: () => this.message.set('Não foi possível atualizar a assinatura.') }); }
  requestData(): void { this.busy.set(true); this.api.requestExport().subscribe({ next: value => { this.exportId.set(value.id); this.exportState.set(value.status); this.message.set('Solicitação recebida. Consulte o andamento para baixar seus dados.'); this.checkExport(); }, error: () => { this.busy.set(false); this.message.set('Não foi possível solicitar seus dados.'); } }); }
  checkExport(): void { if (!this.exportId()) return; this.api.exportStatus(this.exportId()).subscribe({ next: value => { this.exportState.set(value.status); this.busy.set(false); if (value.status === 'READY') this.download(); }, error: () => { this.busy.set(false); this.message.set('Não foi possível consultar a solicitação.'); } }); }
  private download(): void { this.api.downloadExport(this.exportId()).subscribe({ next: blob => { const url = URL.createObjectURL(blob); const anchor = document.createElement('a'); anchor.href = url; anchor.download = 'meus-dados-pequenos-passos.zip'; anchor.click(); URL.revokeObjectURL(url); }, error: () => this.message.set('O arquivo ainda não está disponível para download.') }); }
  changePassword(): void {
    const current = prompt('Digite sua senha atual:'); if (!current) return;
    const next = prompt('Digite a nova senha (mínimo de 12 caracteres):'); if (!next) return;
    this.api.changePassword(current, next).subscribe({ next: () => { this.auth.clear(); void this.router.navigateByUrl('/entrar'); }, error: () => this.message.set('Não foi possível alterar a senha. Confira a senha atual e os requisitos.') });
  }
  logout(): void { this.auth.logout().subscribe({ next: () => void this.router.navigateByUrl('/entrar'), error: () => { this.auth.clear(); void this.router.navigateByUrl('/entrar'); } }); }
  deleteAccount(): void {
    if (!confirm('Excluir a conta remove seus dados pessoais, hábitos e registros. Esta ação não pode ser desfeita. Deseja continuar?')) return;
    const password = prompt('Confirme sua senha para excluir a conta:'); if (!password) return;
    this.api.deleteAccount(password).subscribe({ next: () => { this.auth.clear(); void this.router.navigateByUrl('/entrar'); }, error: () => this.message.set('Não foi possível excluir a conta. Confira sua senha e tente novamente.') });
  }
  unavailable(feature: string): void { alert(`${feature} ainda não foi desenvolvido.`); }
}
