import { Component, input } from '@angular/core';

import { LogStatusIcon } from '../../../shared/log-status-icon/log-status-icon';
import { STATE_LABELS } from '../../../shared/record-state';
import { RecentDay } from '../records-data';

@Component({
  selector: 'app-records-recent',
  imports: [LogStatusIcon],
  templateUrl: './records-recent.html',
  styleUrl: './records-recent.scss',
})
export class RecordsRecent {
  readonly days = input.required<readonly RecentDay[]>();
  protected readonly labels = STATE_LABELS;
}
