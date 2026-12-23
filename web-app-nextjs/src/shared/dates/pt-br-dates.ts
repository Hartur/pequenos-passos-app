/**
 * Datas exibidas no formato `pt-BR`, como o `DatePipe` do Angular. Instantes (`2027-03-10T12:00:00Z`)
 * usam o fuso do navegador; datas sem hora (`2027-03-10`) são datas locais e nunca mudam de dia.
 */

const LONG = new Intl.DateTimeFormat("pt-BR", { day: "numeric", month: "long", year: "numeric" });
const SHORT_MONTH = new Intl.DateTimeFormat("pt-BR", { month: "short" });

const DATE_ONLY = /^(\d{4})-(\d{2})-(\d{2})$/;

function toDate(value: string): Date | null {
  const dateOnly = DATE_ONLY.exec(value);
  const date = dateOnly ? new Date(Number(dateOnly[1]), Number(dateOnly[2]) - 1, Number(dateOnly[3])) : new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

/** "10 de março de 2027" (`d 'de' MMMM 'de' y`); texto vazio para valores ausentes ou inválidos. */
export function formatLongDate(value: string | null | undefined): string {
  const date = value ? toDate(value) : null;
  return date ? LONG.format(date) : "";
}

/** "10 mar. 2027" (`d MMM y`); texto vazio para valores ausentes ou inválidos. */
export function formatShortDate(value: string | null | undefined): string {
  const date = value ? toDate(value) : null;
  return date ? `${date.getDate()} ${SHORT_MONTH.format(date)} ${date.getFullYear()}` : "";
}
