import { NgFor, NgIf } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { FeatureApi, Habit } from '../../feature-api.service';

@Component({
  selector: 'app-habits-page',
  imports: [NgFor, NgIf, FormsModule, MatButtonModule, MatCardModule, MatFormFieldModule, MatInputModule, MatSelectModule, RouterLink],
  templateUrl: './habits-page.html',
  styleUrl: './habits-page.scss',
})
export class HabitsPage implements OnInit {
  private readonly api = inject(FeatureApi);
  readonly habits = signal<Habit[]>([]);
  readonly showForm = signal(false);
  readonly bulkMode = signal(false);
  readonly selected = signal<string[]>([]);
  readonly editing = signal<Habit | null>(null);
  readonly error = signal('');
  readonly weekdays = [{ id: 1, name: 'Seg' }, { id: 2, name: 'Ter' }, { id: 3, name: 'Qua' }, { id: 4, name: 'Qui' }, { id: 5, name: 'Sex' }, { id: 6, name: 'Sáb' }, { id: 7, name: 'Dom' }];
  name = ''; description = ''; category = ''; goal: number | null = null; unit = '';
  frequency: Habit['frequency'] = 'DAILY'; daysOfWeek: number[] = [];
  ngOnInit(): void { this.load(); }
  load(): void { this.api.habits().subscribe({ next: value => this.habits.set(value), error: () => this.error.set('Não foi possível carregar seus hábitos.') }); }
  get active(): Habit[] { return this.habits().filter(h => !h.archivedAt); }
  get archived(): Habit[] { return this.habits().filter(h => !!h.archivedAt); }
  startCreate(): void { this.editing.set(null); this.name = ''; this.description = ''; this.category = ''; this.goal = null; this.unit = ''; this.frequency = 'DAILY'; this.daysOfWeek = []; this.showForm.set(true); }
  startEdit(habit: Habit): void { this.editing.set(habit); this.name = habit.name; this.description = habit.description ?? ''; this.category = habit.category ?? ''; this.goal = habit.goal ?? null; this.unit = habit.unit ?? ''; this.frequency = habit.frequency; this.daysOfWeek = [...habit.daysOfWeek]; this.showForm.set(true); }
  toggleDay(day: number): void { this.daysOfWeek = this.daysOfWeek.includes(day) ? this.daysOfWeek.filter(value => value !== day) : [...this.daysOfWeek, day].sort((a, b) => a - b); }
  save(): void {
    if (this.frequency === 'SELECTED_DAYS' && this.daysOfWeek.length === 0) { this.error.set('Escolha ao menos um dia da semana.'); return; }
    this.error.set('');
    const existing = this.editing();
    const payload: Partial<Habit> = { ...(existing ? { id: existing.id } : {}), name: this.name.trim(), description: this.description.trim(), category: this.category.trim(), goal: this.goal ?? undefined, unit: this.unit.trim(), frequency: this.frequency, daysOfWeek: this.frequency === 'SELECTED_DAYS' ? this.daysOfWeek : [], startDate: existing?.startDate ?? new Date().toLocaleDateString('sv-SE') };
    this.api.saveHabit(payload).subscribe({ next: () => { this.showForm.set(false); this.load(); }, error: () => this.error.set('Não foi possível salvar. Verifique os dados e o limite do seu plano.') });
  }
  toggle(id: string): void { this.selected.update(list => list.includes(id) ? list.filter(x => x !== id) : [...list, id]); }
  removeSelected(): void { if (!this.selected().length || !confirm(`Excluir ${this.selected().length} hábito(s)? Os registros também serão removidos.`)) return; this.selected().forEach((id, i, all) => this.api.deleteHabit(id).subscribe({ next: () => { if (i === all.length - 1) { this.selected.set([]); this.bulkMode.set(false); this.load(); } }, error: () => this.error.set('Não foi possível excluir todos os hábitos selecionados.') })); }
  archive(habit: Habit): void { this.api.archiveHabit(habit.id).subscribe({ next: () => this.load(), error: () => this.error.set('Não foi possível arquivar o hábito.') }); }
  unarchive(habit: Habit): void { this.api.unarchiveHabit(habit.id).subscribe({ next: () => this.load(), error: () => this.error.set('Não foi possível reativar o hábito. Confira o limite do seu plano.') }); }
  cancelForm(): void { this.showForm.set(false); }
}
