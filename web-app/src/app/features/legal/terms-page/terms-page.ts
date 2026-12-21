import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TERMS_VERSION } from '../terms-version';

@Component({
  selector: 'app-terms-page',
  imports: [RouterLink],
  templateUrl: './terms-page.html',
  styleUrl: './terms-page.scss',
})
export class TermsPage {
  readonly version = TERMS_VERSION;
}
