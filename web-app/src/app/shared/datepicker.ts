import { Injectable, Provider } from '@angular/core';
import { provideNativeDateAdapter } from '@angular/material/core';
import { MatDatepickerIntl } from '@angular/material/datepicker';

/** Textos do calendário do Material lidos pelo leitor de tela. */
@Injectable()
export class PtBrDatepickerIntl extends MatDatepickerIntl {
  override calendarLabel = 'Calendário';
  override openCalendarLabel = 'Abrir calendário';
  override closeCalendarLabel = 'Fechar calendário';
  override prevMonthLabel = 'Mês anterior';
  override nextMonthLabel = 'Próximo mês';
  override prevYearLabel = 'Ano anterior';
  override nextYearLabel = 'Próximo ano';
  override prevMultiYearLabel = '24 anos anteriores';
  override nextMultiYearLabel = 'Próximos 24 anos';
  override switchToMonthViewLabel = 'Escolher data';
  override switchToMultiYearViewLabel = 'Escolher mês e ano';
  override startDateLabel = 'Data inicial';
  override endDateLabel = 'Data final';
  override comparisonDateLabel = 'Período de comparação';

  override formatYearRangeLabel(start: string, end: string): string {
    return `${start} a ${end}`;
  }
}

/** Datas como `Date` local, no formato do `LOCALE_ID`. Use nos `providers` do componente, para o calendário não entrar no pacote inicial. */
export function provideDatepicker(): Provider[] {
  return [...provideNativeDateAdapter(), { provide: MatDatepickerIntl, useClass: PtBrDatepickerIntl }];
}
