import { DatePipe, NgFor, NgIf } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatRadioModule } from '@angular/material/radio';
import { Router } from '@angular/router';
import { RouterLink } from '@angular/router';
import { ActiveHabitChoice, FeatureApi } from '../../feature-api.service';

@Component({
  selector: 'app-active-habit-page',
  imports: [DatePipe, NgFor, NgIf, FormsModule, MatButtonModule, MatCardModule, MatRadioModule, RouterLink],
  templateUrl: './active-habit-page.html',
  styleUrl: './active-habit-page.scss',
})
export class ActiveHabitPage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly router = inject(Router);
  readonly choice = signal<ActiveHabitChoice | null>(null);
  readonly selected = signal('');
  readonly error = signal('');
  ngOnInit(): void { this.api.activeHabitChoice().subscribe({ next: value => { this.choice.set(value); if (!value.pending) void this.router.navigateByUrl('/hoje'); }, error: () => this.error.set('Não foi possível consultar a escolha do hábito.') }); }
  confirm(): void {
    const id = this.selected(); const candidate = this.choice()?.candidates.find(c => c.id === id);
    if (!candidate || !confirm(`Manter “${candidate.name}” como seu hábito ativo? Essa escolha não poderá ser trocada enquanto sua conta estiver no plano gratuito. Os demais hábitos ficarão guardados por três meses e depois serão removidos, a menos que você assine novamente.`)) return;
    this.api.chooseHabit(id).subscribe({ next: () => void this.router.navigateByUrl('/hoje'), error: () => this.error.set('Não foi possível registrar a escolha. Tente novamente.') });
  }
}
