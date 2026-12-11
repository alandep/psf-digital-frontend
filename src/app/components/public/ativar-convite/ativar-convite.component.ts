import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { cnpjValidator, cpfValidator } from '../../../shared/validators/br-document.validators';
import { PasswordStrength, evaluatePasswordStrength, matchesControl, passwordPolicyValidator } from '../../../shared/validators/password.validators';
import { PAISES, formatarTelefone, telefoneInternacional } from '../../../shared/data/paises';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { DOCUMENTOS_FISCAIS } from '../../../services/super-admin/convites-http.service';
import {
  ConviteAtivacaoHttpService, ConviteAtivado, ConvitePublico, DadosAtivacao
} from '../../../services/convites/convite-ativacao-http.service';

const ROTULOS: Record<string, string> = {
  nome: 'Nome', telefone: 'Telefone', senha: 'Senha', cpf: 'CPF', docTipo: 'Documento', docNumero: 'Número do documento',
  docPais: 'País do documento', razaoSocial: 'Razão social', paisEmpresa: 'País da empresa', cnpj: 'CNPJ',
  taxIdType: 'Documento fiscal', taxId: 'Número fiscal', email: 'E-mail', aceite: 'Termos'
};

/** Ativação do Convite de Experimentação: dados pessoais (CPF ou documento estrangeiro), empresa, senha e termos. */
@Component({
  selector: 'app-ativar-convite',
  standalone: true,
  imports: [CommonModule, RouterModule, ReactiveFormsModule, MatButtonModule, MatIconModule, MatInputModule, MatFormFieldModule,
    MatSelectModule, MatCheckboxModule, MatButtonToggleModule, MatProgressSpinnerModule, MatProgressBarModule, InputMaskDirective],
  templateUrl: './ativar-convite.component.html',
  styleUrls: ['../signup/signup.component.scss', './ativar-convite.component.scss'],
})
export class AtivarConviteComponent implements OnInit {
  private fb = inject(FormBuilder);
  private route = inject(ActivatedRoute);
  private http = inject(ConviteAtivacaoHttpService);

  readonly paises = PAISES;
  readonly documentosFiscais = DOCUMENTOS_FISCAIS;
  readonly documentosPessoais = [
    { valor: 'PASSAPORTE', rotulo: 'Passaporte' }, { valor: 'DOC_NACIONAL', rotulo: 'Documento nacional de identidade' },
    { valor: 'NIF', rotulo: 'NIF (número fiscal pessoal)' }, { valor: 'OUTRO', rotulo: 'Outro documento' }
  ];
  readonly totalSteps = 3;
  readonly carregando = signal(true);
  readonly convite = signal<ConvitePublico | null>(null);
  readonly erroLink = signal<string | null>(null);
  readonly enviando = signal(false);
  readonly erros = signal<string[]>([]);
  readonly ativado = signal<ConviteAtivado | null>(null);
  step = 1;
  hidePassword = true;
  hideConfirm = true;
  passwordStrength: PasswordStrength = evaluatePasswordStrength('');
  private token = '';

  pessoa = this.fb.group({
    nome: ['', Validators.required],
    telefone: [''],
    tipoIdentidade: ['CPF' as 'CPF' | 'ESTRANGEIRO'],
    cpf: ['', [Validators.required, cpfValidator()]],
    docTipo: ['PASSAPORTE'],
    docNumero: [''],
    docPais: ['']
  });
  empresa = this.fb.group({
    paisEmpresa: ['BR', Validators.required],
    cnpj: ['', [Validators.required, cnpjValidator()]],
    taxIdType: [null as string | null],
    taxId: [''],
    razaoSocial: ['', Validators.required],
    nomeFantasia: [''],
    segmento: ['']
  });
  acesso = this.fb.group({
    senha: ['', [Validators.required, Validators.minLength(8), passwordPolicyValidator()]],
    confirmar: ['', [Validators.required, matchesControl('senha')]],
    aceiteTermos: [false, Validators.requiredTrue],
    aceitePrivacidade: [false, Validators.requiredTrue]
  });

  ngOnInit(): void {
    this.pessoa.controls.tipoIdentidade.valueChanges.subscribe((t) => this.ajustarIdentidade(t ?? 'CPF'));
    this.empresa.controls.paisEmpresa.valueChanges.subscribe((p) => this.ajustarEmpresa(p ?? 'BR'));
    this.acesso.controls.senha.valueChanges.subscribe((v) => {
      this.passwordStrength = evaluatePasswordStrength(v);
      this.acesso.controls.confirmar.updateValueAndValidity();
    });
    this.token = this.route.snapshot.queryParamMap.get('token') ?? '';
    if (!this.token) {
      this.erroLink.set('Link de convite incompleto. Abra o link exatamente como recebido no e-mail.');
      this.carregando.set(false);
      return;
    }
    this.http.consultar(this.token).subscribe({
      next: (c) => { this.preencher(c); this.convite.set(c); this.carregando.set(false); },
      error: (e: Error) => { this.erroLink.set(e.message); this.carregando.set(false); }
    });
  }

  private preencher(c: ConvitePublico): void {
    const br = c.pais === 'BR';
    this.pessoa.patchValue({ nome: c.nome, telefone: c.telefone ? formatarTelefone(c.telefone) : '', tipoIdentidade: br ? 'CPF' : 'ESTRANGEIRO', docPais: br ? '' : c.pais });
    this.empresa.patchValue({
      paisEmpresa: c.pais, cnpj: c.cnpj ?? '', taxIdType: c.taxIdType, taxId: c.taxId ?? '', razaoSocial: c.empresa,
      segmento: c.segmento ?? ''
    });
    this.ajustarIdentidade(br ? 'CPF' : 'ESTRANGEIRO');
    this.ajustarEmpresa(c.pais);
  }

  private ajustarIdentidade(t: string): void {
    const f = this.pessoa.controls;
    if (t === 'CPF') {
      f.cpf.setValidators([Validators.required, cpfValidator()]);
      [f.docTipo, f.docNumero, f.docPais].forEach((c) => c.clearValidators());
    } else {
      f.cpf.clearValidators();
      f.docTipo.setValidators(Validators.required);
      f.docNumero.setValidators([Validators.required, Validators.minLength(4)]);
      f.docPais.setValidators(Validators.required);
    }
    [f.cpf, f.docTipo, f.docNumero, f.docPais].forEach((c) => c.updateValueAndValidity({ emitEvent: false }));
  }

  private ajustarEmpresa(p: string): void {
    const f = this.empresa.controls;
    if (p === 'BR') { f.cnpj.setValidators([Validators.required, cnpjValidator()]); } else { f.cnpj.clearValidators(); }
    f.cnpj.updateValueAndValidity({ emitEvent: false });
  }

  estrangeiro(): boolean { return this.pessoa.controls.tipoIdentidade.value === 'ESTRANGEIRO'; }
  empresaBrasileira(): boolean { return this.empresa.controls.paisEmpresa.value === 'BR'; }
  ddi(): string { return PAISES.find((p) => p.codigo === (this.convite()?.pais ?? 'BR'))?.ddi ?? '55'; }

  msg(form: 'pessoa' | 'empresa' | 'acesso', campo: string, padrao: string): string {
    const f = this[form] as unknown as { get(p: string): { getError(e: string): unknown } | null };
    return (f.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  avancar(): void {
    const f = this.step === 1 ? this.pessoa : this.empresa;
    if (f.invalid) { f.markAllAsTouched(); return; }
    this.step += 1;
  }
  voltar(): void { if (this.step > 1) { this.step -= 1; } }

  ativar(): void {
    if (this.acesso.invalid) { this.acesso.markAllAsTouched(); return; }
    const p = this.pessoa.getRawValue();
    const e = this.empresa.getRawValue();
    const a = this.acesso.getRawValue();
    const cpf = p.tipoIdentidade === 'CPF';
    const br = e.paisEmpresa === 'BR';
    const dados: DadosAtivacao = {
      nome: (p.nome ?? '').trim(), telefone: telefoneInternacional(p.telefone, this.convite()?.pais), senha: a.senha ?? '',
      cpf: cpf ? p.cpf || null : null, docTipo: cpf ? null : p.docTipo || null, docNumero: cpf ? null : (p.docNumero ?? '').trim() || null,
      docPais: cpf ? null : p.docPais || null, razaoSocial: (e.razaoSocial ?? '').trim(), nomeFantasia: (e.nomeFantasia ?? '').trim() || null,
      segmento: (e.segmento ?? '').trim() || null, paisEmpresa: e.paisEmpresa ?? 'BR', cnpj: br ? e.cnpj || null : null,
      taxIdType: br ? null : e.taxIdType || null, taxId: br ? null : (e.taxId ?? '').trim() || null,
      aceiteTermos: !!a.aceiteTermos, aceitePrivacidade: !!a.aceitePrivacidade
    };
    this.enviando.set(true);
    this.erros.set([]);
    this.http.ativar(this.token, dados).subscribe({
      next: (r) => { this.enviando.set(false); this.ativado.set(r); },
      error: (err: Error) => {
        this.enviando.set(false);
        aplicarErrosCampos(this.empresa, err, ROTULOS);
        aplicarErrosCampos(this.acesso, err, ROTULOS);
        const m = aplicarErrosCampos(this.pessoa, err, ROTULOS);
        const campos = (err as Error & { errors?: { field?: string }[] }).errors?.map((x) => x.field) ?? [];
        if (campos.some((c) => ['nome', 'telefone', 'cpf', 'docTipo', 'docNumero', 'docPais'].includes(c ?? ''))) { this.step = 1; }
        else if (campos.some((c) => ['razaoSocial', 'paisEmpresa', 'cnpj', 'taxIdType', 'taxId'].includes(c ?? ''))) { this.step = 2; }
        this.erros.set(m.length ? m : [err.message]);
      }
    });
  }
}
