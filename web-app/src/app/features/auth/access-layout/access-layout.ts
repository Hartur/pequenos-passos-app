import { Component } from '@angular/core';
import { BrandLogo } from '../../../shared/brand-logo/brand-logo';

/** Telas de acesso: painel da marca ao lado do formulário, em uma coluna nas telas estreitas. */
@Component({
  selector: 'app-access-layout',
  imports: [BrandLogo],
  templateUrl: './access-layout.html',
  styleUrl: './access-layout.scss',
})
export class AccessLayout {
  // Posições das cinco pegadas da trilha decorativa, como no desenho.
  protected readonly trail = [
    { x: 20, y: 70 },
    { x: 80, y: 52 },
    { x: 140, y: 62 },
    { x: 200, y: 40 },
    { x: 262, y: 46 },
  ];
}
