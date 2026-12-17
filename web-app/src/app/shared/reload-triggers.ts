import { EMPTY, Observable, filter, fromEvent, merge } from 'rxjs';

/** Volta à aba ou reconexão: os dados podem ter mudado em outro lugar. */
export function reloadTriggers(document: Document): Observable<Event> {
  const tabShown = fromEvent(document, 'visibilitychange').pipe(filter(() => document.visibilityState === 'visible'));
  const reconnected = document.defaultView ? fromEvent(document.defaultView, 'online') : EMPTY;
  return merge(tabShown, reconnected);
}
