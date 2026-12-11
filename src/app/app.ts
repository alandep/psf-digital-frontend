import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { capturarUtm } from './services/public-billing/public-billing.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  constructor() {
    // Atribuicao de lead: guarda a utm/referer da entrada para o formulario de demonstracao.
    if (typeof window !== 'undefined') { capturarUtm(); }
  }
}
