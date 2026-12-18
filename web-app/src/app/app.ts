import { Component } from '@angular/core';
import { AppShell } from './shared/app-shell/app-shell';
import { TestEnvironmentBanner } from './shared/test-environment-banner/test-environment-banner';

@Component({
  selector: 'app-root',
  imports: [TestEnvironmentBanner, AppShell],
  templateUrl: './app.html',
})
export class App {}
