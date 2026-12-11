import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { ReactiveFormsModule, FormBuilder, Validators, FormGroup } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { PublicHeaderComponent } from '../public-header/public-header.component';
import { PublicFooterComponent } from '../public-footer/public-footer.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { environment } from '../../../../environments/environment';

interface Channel {
  id: string;
  label: string;
  value: string;
  icon: string;
  href?: string;
}

/**
 * Fale Conosco: a mensagem vira uma solicitação real (POST /bff/public/signup/demo, origem CONTATO), entra nos Leads do
 * SaaS e é enviada por e-mail à equipe comercial. Os canais vêm das configurações institucionais públicas.
 */
@Component({
  selector: 'app-contact',
  standalone: true,
  imports: [
    CommonModule, RouterModule, ReactiveFormsModule,
    MatFormFieldModule, MatInputModule, MatSelectModule,
    MatIconModule, MatSnackBarModule, InputMaskDirective,
    PublicHeaderComponent, PublicFooterComponent,
  ],
  templateUrl: './contact.component.html',
  styleUrls: ['./contact.component.scss'],
})
export class ContactComponent implements OnInit {
  private fb = inject(FormBuilder);
  private snackBar = inject(MatSnackBar);
  private http = inject(HttpClient);
  private readonly api = environment.bffBaseUrl;

  subjects = ['Comercial', 'Suporte', 'Parcerias', 'Imprensa', 'Outros'];
  channels: Channel[] = [];
  enviando = false;

  form: FormGroup = this.fb.group({
    nome: ['', [Validators.required, Validators.maxLength(200)]],
    email: ['', [Validators.required, Validators.email]],
    telefone: ['', [Validators.required, Validators.minLength(14)]],
    empresa: ['', [Validators.required, Validators.maxLength(200)]],
    assunto: ['', Validators.required],
    mensagem: ['', [Validators.required, Validators.maxLength(3800)]],
  });

  ngOnInit(): void {
    this.http.get<{ key: string; value: string }[]>(`${this.api}/bff/public/settings`).subscribe({
      next: (l) => {
        const v = (k: string) => (l ?? []).find((s) => s.key === k)?.value?.trim();
        const c: Channel[] = [];
        if (v('COMMERCIAL_EMAIL')) c.push({ id: 'comercial', label: 'Comercial', value: v('COMMERCIAL_EMAIL')!, icon: 'storefront', href: 'mailto:' + v('COMMERCIAL_EMAIL') });
        if (v('SUPPORT_EMAIL')) c.push({ id: 'suporte', label: 'Suporte', value: v('SUPPORT_EMAIL')!, icon: 'support_agent', href: 'mailto:' + v('SUPPORT_EMAIL') });
        if (v('COMPANY_ADDRESS')) c.push({ id: 'endereco', label: 'Endereço', value: v('COMPANY_ADDRESS')!, icon: 'location_on' });
        this.channels = c;
      },
      error: () => (this.channels = []),
    });
  }

  trackById(_: number, item: Channel): string { return item.id; }

  submit(): void {
    if (this.form.invalid || this.enviando) {
      this.form.markAllAsTouched();
      return;
    }
    const f = this.form.getRawValue();
    this.enviando = true;
    this.http
      .post(`${this.api}/bff/public/signup/demo`, {
        nome: f.nome,
        email: f.email,
        telefone: f.telefone,
        empresa: f.empresa,
        mensagem: `[${f.assunto}] ${f.mensagem}`,
        origem: 'CONTATO',
      })
      .subscribe({
        next: () => {
          this.enviando = false;
          this.snackBar.open('Mensagem enviada. Nossa equipe entrará em contato.', 'Fechar', { duration: 5000 });
          this.form.reset();
        },
        error: (e: { error?: { message?: string }; status?: number }) => {
          this.enviando = false;
          const msg = e?.status === 429 ? 'Muitas mensagens em pouco tempo. Tente novamente mais tarde.' : e?.error?.message;
          this.snackBar.open(msg || 'Não foi possível enviar a mensagem agora.', 'Fechar', { duration: 6000 });
        },
      });
  }
}
