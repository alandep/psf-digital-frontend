import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatSelectModule } from '@angular/material/select';
import { MatFormFieldModule } from '@angular/material/form-field';
import { Observable, catchError, forkJoin, of } from 'rxjs';

import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { LogisticsHttpService } from '../../../../services/logistics/logistics-http.service';
import { DueHttpService } from '../../../../services/due/due-http.service';
import { ReHttpService } from '../../../../services/re/re-http.service';
import { InvoicesHttpService } from '../../../../services/invoices/invoices-http.service';
import { PackingListsHttpService } from '../../../../services/packing-lists/packing-lists-http.service';
import { BillsOfLadingHttpService } from '../../../../services/bills-of-lading/bills-of-lading-http.service';
import { CertificadosHttpService } from '../../../../services/certificados/certificados-http.service';
import { AuthProfileService } from '../../../../../services/authProfileService';
import {
  Arquivo, DocumentacaoDetalhe, DocumentacaoInput, GerarDocumentosResultado, OcrResultado, StatusOficial
} from '../../../../../types/embarque';
import { TAB_STYLES, formatarDataHora, formatarTamanho } from './embarque-tab.shared';

type DocCampo = 'dueId' | 'reId' | 'invoiceId' | 'packingListId' | 'billOfLadingId' | 'certificateId';

interface DocCampoCfg {
  campo: DocCampo;
  label: string;
  rota: string;
}

const MAX_BYTES = 15 * 1024 * 1024;
const MIMES = ['application/pdf', 'image/png', 'image/jpeg'];
const OCR_KINDS = ['COMMERCIAL_INVOICE', 'PACKING_LIST', 'BILL_OF_LADING', 'CERTIFICADO_EXPORTACAO'];
const FONTE_POR_KIND: Record<string, string> = { DUE: 'Siscomex', LPCO: 'MAPA', PTAX: 'BACEN' };

@Component({
  selector: 'app-embarque-documentacao-tab',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ReactiveFormsModule, RouterLink, MatButtonModule, MatIconModule, MatProgressSpinnerModule, MatCheckboxModule,
    MatSelectModule, MatFormFieldModule, RefAutocompleteComponent
  ],
  styles: [TAB_STYLES],
  template: `
    <h3 class="tab-title"><mat-icon>description</mat-icon> Documentação Aduaneira</h3>

    @if (!embarqueId()) {
      <div class="aviso-salvar"><mat-icon>info</mat-icon> Salve o embarque para habilitar</div>
    } @else {
      @if (erro()) { <p class="erro" role="alert">{{ erro() }}</p> }
      @if (carregando()) { <mat-spinner diameter="28"></mat-spinner> }

      <form [formGroup]="form">
        <div class="cards-grid">
          @for (c of campos; track c.campo) {
            <div class="card">
              <h4>{{ c.label }}</h4>
              <div class="row">
                <app-ref-autocomplete [formControlName]="c.campo" [label]="c.label" [options]="opcoes()[c.campo]"
                                      [loading]="carregandoOpcoes()"></app-ref-autocomplete>
                @if (form.controls[c.campo].value) {
                  <a mat-button [routerLink]="c.rota" [queryParams]="{ id: form.controls[c.campo].value }"
                     target="_blank">abrir</a>
                }
              </div>
            </div>
          }
          @if (ruc()) {
            <div class="card">
              <h4>RUC</h4>
              <div class="value">{{ ruc()!.numero || ruc()!.id }}</div>
              @if (ruc()!.status) { <div class="muted">{{ ruc()!.status }}</div> }
            </div>
          }
          <div class="card">
            <div class="label">Status Vigiagro</div>
            <div class="value">{{ statusOficial()?.statusVigiagro || '—' }}</div>
          </div>
          <div class="card">
            <div class="label">Liberação MAPA</div>
            <div class="value">{{ statusOficial()?.liberacaoMapa || '—' }}</div>
          </div>
        </div>
        @if (detalhe(); as d) {
          <p class="muted">Documentos presentes: {{ d.documentosPresentes ?? 0 }} / {{ d.documentosObrigatorios ?? 0 }}</p>
        }
        <div class="actions">
          <button mat-raised-button color="primary" type="button" (click)="salvarVinculos()"
                  [disabled]="bloqueado() || salvando()">
            <mat-icon>link</mat-icon> Salvar vínculos
          </button>
        </div>
      </form>

      <div class="cards-grid" style="margin-top:16px">
        <div class="card wide">
          <h4>Status oficial</h4>
          <div class="actions">
            <button mat-stroked-button type="button" (click)="consultarStatus()" [disabled]="consultando()">
              <mat-icon>fact_check</mat-icon> Consultar status oficial
            </button>
            @if (consultando()) { <mat-spinner diameter="20"></mat-spinner> }
          </div>
          @if (erroStatus()) { <p class="erro" role="alert">{{ erroStatus() }}</p> }
          @if (statusOficial(); as s) {
            @for (i of s.itens; track i.kind) {
              <p>
                <strong>Fonte: {{ i.source || fonte(i.kind) }}</strong>
                @if (i.queriedAt) { · Consulta em {{ dt(i.queriedAt) }} }
                @if (i.status) { · {{ i.status }} }
                @if (i.estado === 'NAO_CONFIGURADO') {
                  <span class="badge warn-b">NAO_CONFIGURADO</span>
                  <span class="warn"> Integração oficial não configurada para este ambiente.</span>
                } @else if (i.estado === 'ERRO') {
                  <span class="badge err-b">ERRO</span>
                  <span class="erro"> Falha na consulta oficial{{ i.codigoErro ? ' (' + i.codigoErro + ')' : '' }}.</span>
                }
              </p>
            }
            @if (s.itens.length === 0) { <p class="muted">Nenhuma consulta oficial disponível.</p> }
          }
        </div>

        <div class="card wide">
          <h4>Gerar Documentos</h4>
          <div class="actions">
            <button mat-raised-button color="primary" type="button" (click)="gerar()"
                    [disabled]="bloqueado() || !podeEditar() || gerando()">
              <mat-icon>auto_awesome</mat-icon> Gerar Documentos
            </button>
            @if (!podeEditar()) { <span class="muted">Sem permissão para gerar documentos.</span> }
            @if (gerando()) { <mat-spinner diameter="20"></mat-spinner> }
          </div>
          @if (erroGerar()) { <p class="erro" role="alert">{{ erroGerar() }}</p> }
          @if (geracao(); as g) {
            @if (g.criados.length) {
              <p><strong>Criados:</strong> @for (x of g.criados; track x.id) { <span class="badge ok-b">{{ x.documento }} {{ x.numero }}</span> }</p>
            }
            @if (g.reutilizados.length) {
              <p><strong>Reutilizados:</strong> @for (x of g.reutilizados; track x.id) { <span class="badge">{{ x.documento }} {{ x.numero }}</span> }</p>
            }
            @if (g.omitidos.length) {
              <p><strong>Omitidos:</strong></p>
              <ul>
                @for (o of g.omitidos; track o.documento) {
                  <li>{{ o.documento }}: faltam {{ o.camposFaltantes.join(', ') }}</li>
                }
              </ul>
            }
          }
        </div>

        <div class="card wide">
          <h4>Anexos</h4>
          <div class="actions">
            <mat-form-field appearance="outline" style="width:260px">
              <mat-select [value]="tipoAnexo()" (selectionChange)="tipoAnexo.set($event.value)" aria-label="Tipo do documento">
                @for (k of tiposAnexo; track k.value) { <mat-option [value]="k.value">{{ k.label }}</mat-option> }
              </mat-select>
            </mat-form-field>
            <input #arq type="file" hidden accept="application/pdf,image/png,image/jpeg"
                   (change)="onArquivo($event); arq.value = ''">
            <button mat-stroked-button type="button" (click)="arq.click()" [disabled]="bloqueado() || !podeEditar() || enviando()">
              <mat-icon>upload_file</mat-icon> Anexar (PDF/PNG/JPEG até 15MB)
            </button>
            @if (enviando()) { <mat-spinner diameter="20"></mat-spinner> }
          </div>
          @if (erroAnexo()) { <p class="erro" role="alert">{{ erroAnexo() }}</p> }
          @if (arquivos().length === 0) {
            <p class="muted">Nenhum anexo.</p>
          } @else {
            <table class="tbl">
              <thead><tr><th>Arquivo</th><th>Tipo</th><th>Tamanho</th><th>Enviado em</th><th></th></tr></thead>
              <tbody>
                @for (a of arquivos(); track a.id) {
                  <tr>
                    <td>{{ a.fileName }}</td>
                    <td>{{ a.docKind }}</td>
                    <td>{{ tam(a.sizeBytes) }}</td>
                    <td>{{ dt(a.uploadedAt) }}</td>
                    <td>
                      <button mat-button type="button" (click)="baixar(a)"><mat-icon>download</mat-icon> Baixar</button>
                      @if (ocrSuportado(a)) {
                        <button mat-button type="button" (click)="extrair(a)" [disabled]="bloqueado() || !podeEditar() || ocrEmCurso() === a.id">
                          <mat-icon>document_scanner</mat-icon> Extrair por OCR
                        </button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          }

          @if (ocr(); as o) {
            <h4 style="margin-top:16px">Sugestões do OCR</h4>
            @if (!o.ocrDisponivel) {
              <p class="erro" role="alert">
                {{ o.discrepancias[0] || 'Falha ao extrair o documento por OCR. O arquivo foi mantido.' }}
              </p>
            } @else {
              <p class="muted">Pontuação de completude: {{ o.score }}% @if (o.needsReview) { · <span class="warn">requer revisão</span> }</p>
              @if (o.discrepancias.length) {
                <ul class="warn">@for (d of o.discrepancias; track d) { <li>{{ d }}</li> }</ul>
              }
              @if (o.sugestoes.length === 0) {
                <p class="muted">Nenhuma sugestão de preenchimento.</p>
              } @else {
                <table class="tbl">
                  <thead><tr><th></th><th>Campo</th><th>Valor atual</th><th>Valor sugerido</th><th>Confiança</th></tr></thead>
                  <tbody>
                    @for (s of o.sugestoes; track s.campo) {
                      <tr>
                        <td><mat-checkbox [checked]="selecionados().has(s.campo)" (change)="alternar(s.campo, $event.checked)"
                                          [disabled]="bloqueado() || !podeEditar()"></mat-checkbox></td>
                        <td>{{ s.campo }}</td>
                        <td>{{ s.valorAtual || '—' }}</td>
                        <td>{{ s.valorSugerido || '—' }}</td>
                        <td>{{ (s.confianca * 100).toFixed(0) }}%</td>
                      </tr>
                    }
                  </tbody>
                </table>
                <div class="actions">
                  <button mat-raised-button color="primary" type="button" (click)="aplicar()"
                          [disabled]="bloqueado() || !podeEditar() || selecionados().size === 0 || aplicando()">
                    <mat-icon>done_all</mat-icon> Aplicar selecionados
                  </button>
                </div>
              }
            }
          }
          @if (erroOcr()) { <p class="erro" role="alert">{{ erroOcr() }}</p> }
          @if (msgOcr()) { <p class="ok">{{ msgOcr() }}</p> }
        </div>
      </div>
    }
  `
})
export class EmbarqueDocumentacaoTabComponent {
  readonly embarqueId = input<string | null>(null);
  readonly somenteLeitura = input(false);

  private readonly api = inject(LogisticsHttpService);
  private readonly due = inject(DueHttpService);
  private readonly re = inject(ReHttpService);
  private readonly invoices = inject(InvoicesHttpService);
  private readonly packing = inject(PackingListsHttpService);
  private readonly bls = inject(BillsOfLadingHttpService);
  private readonly certs = inject(CertificadosHttpService);
  private readonly auth = inject(AuthProfileService);

  readonly campos: DocCampoCfg[] = [
    { campo: 'dueId', label: 'DU-E', rota: '/documentos/due' },
    { campo: 'invoiceId', label: 'Invoice', rota: '/documentos/invoice' },
    { campo: 'packingListId', label: 'Packing List', rota: '/documentos/packing-list' },
    { campo: 'billOfLadingId', label: 'Bill of Lading', rota: '/documentos/bill-of-lading' },
    { campo: 'reId', label: 'RE', rota: '/documentos/re' },
    { campo: 'certificateId', label: 'Certificado fitossanitário', rota: '/documentos/certificados' }
  ];
  readonly tiposAnexo = [
    { value: 'COMMERCIAL_INVOICE', label: 'Invoice' },
    { value: 'PACKING_LIST', label: 'Packing List' },
    { value: 'BILL_OF_LADING', label: 'Bill of Lading' },
    { value: 'CERTIFICADO_EXPORTACAO', label: 'Certificado' },
    { value: 'OUTRO', label: 'Outro' }
  ];

  readonly form = new FormGroup({
    dueId: new FormControl<string>('', { nonNullable: true }),
    reId: new FormControl<string>('', { nonNullable: true }),
    invoiceId: new FormControl<string>('', { nonNullable: true }),
    packingListId: new FormControl<string>('', { nonNullable: true }),
    billOfLadingId: new FormControl<string>('', { nonNullable: true }),
    certificateId: new FormControl<string>('', { nonNullable: true })
  });

  readonly opcoes = signal<Record<DocCampo, RefOption[]>>({
    dueId: [], reId: [], invoiceId: [], packingListId: [], billOfLadingId: [], certificateId: []
  });
  readonly carregandoOpcoes = signal(false);
  readonly carregando = signal(false);
  readonly erro = signal('');
  readonly detalhe = signal<DocumentacaoDetalhe | null>(null);
  readonly salvando = signal(false);

  readonly statusOficial = signal<StatusOficial | null>(null);
  readonly consultando = signal(false);
  readonly erroStatus = signal('');

  readonly geracao = signal<GerarDocumentosResultado | null>(null);
  readonly gerando = signal(false);
  readonly erroGerar = signal('');

  readonly arquivos = signal<Arquivo[]>([]);
  readonly tipoAnexo = signal('COMMERCIAL_INVOICE');
  readonly enviando = signal(false);
  readonly erroAnexo = signal('');
  readonly ocr = signal<OcrResultado | null>(null);
  readonly ocrEmCurso = signal<string | null>(null);
  readonly selecionados = signal<Set<string>>(new Set());
  readonly aplicando = signal(false);
  readonly erroOcr = signal('');
  readonly msgOcr = signal('');

  readonly ruc = computed(() => this.detalhe()?.documentos?.find((d) => d.tipo?.toUpperCase() === 'RUC') ?? null);
  readonly bloqueado = computed(() => this.somenteLeitura() || !this.embarqueId());

  readonly dt = formatarDataHora;
  readonly tam = formatarTamanho;

  constructor() {
    effect(() => {
      const id = this.embarqueId();
      const ro = this.somenteLeitura();
      untracked(() => {
        if (ro) this.form.disable({ emitEvent: false }); else this.form.enable({ emitEvent: false });
        if (id) this.carregar(id);
      });
    });
  }

  podeEditar(): boolean {
    return this.auth.can(this.auth.routeToScreenId('logistica/embarque'), 'edit');
  }

  fonte(kind: string): string { return FONTE_POR_KIND[kind] ?? kind; }
  ocrSuportado(a: Arquivo): boolean { return OCR_KINDS.includes(a.docKind); }

  private carregar(id: string): void {
    this.carregando.set(true);
    this.erro.set('');
    this.carregarOpcoes();
    this.api.getDocumentacao(id).subscribe({
      next: (d) => {
        this.detalhe.set(d);
        this.form.patchValue({
          dueId: d.dueId ?? '', reId: d.reId ?? '', invoiceId: d.invoiceId ?? '',
          packingListId: d.packingListId ?? '', billOfLadingId: d.billOfLadingId ?? '',
          certificateId: d.certificateId ?? ''
        }, { emitEvent: false });
        this.garantirOpcoesVinculadas(d);
        this.carregando.set(false);
      },
      error: (e: Error) => { this.erro.set(e.message); this.carregando.set(false); }
    });
    this.api.getStatusOficial(id).subscribe({
      next: (s) => this.statusOficial.set(s),
      error: () => { /* leitura inicial é opcional; a consulta manual mostra o erro */ }
    });
    this.listarArquivos(id);
  }

  private carregarOpcoes(): void {
    this.carregandoOpcoes.set(true);
    const seguro = <T>(o: Observable<T[]>) => o.pipe(catchError(() => of([] as T[])));
    forkJoin({
      due: seguro(this.due.listar()),
      re: seguro(this.re.listar()),
      inv: seguro(this.invoices.listar()),
      pl: seguro(this.packing.listar()),
      bl: seguro(this.bls.listar()),
      cert: seguro(this.certs.listar())
    }).subscribe((r) => {
      const atual = this.opcoes();
      this.opcoes.set({
        dueId: this.mesclar(atual.dueId, r.due.map((x) => ({ value: x.id, nome: x.numeroOficial || x.dueNumber }))),
        reId: this.mesclar(atual.reId, r.re.map((x) => ({ value: x.id, nome: x.reNumber }))),
        invoiceId: this.mesclar(atual.invoiceId, r.inv.map((x) => ({ value: x.id, nome: x.invoiceNumber }))),
        packingListId: this.mesclar(atual.packingListId, r.pl.map((x) => ({ value: x.id, nome: x.packingListNumber }))),
        billOfLadingId: this.mesclar(atual.billOfLadingId, r.bl.map((x) => ({ value: x.id, nome: x.blNumber }))),
        certificateId: this.mesclar(atual.certificateId, r.cert.map((x) => ({ value: x.id, nome: x.certificateNumber })))
      });
      this.carregandoOpcoes.set(false);
    });
  }

  private mesclar(atual: RefOption[], novas: RefOption[]): RefOption[] {
    const ids = new Set(novas.map((o) => o.value));
    return [...novas, ...atual.filter((o) => !ids.has(o.value))];
  }

  /** Garante que documentos já vinculados apareçam no combo mesmo fora da lista retornada. */
  private garantirOpcoesVinculadas(d: DocumentacaoDetalhe): void {
    const porTipo: Record<string, DocCampo> = {
      DUE: 'dueId', RE: 'reId', INVOICE: 'invoiceId', PACKING_LIST: 'packingListId',
      BILL_OF_LADING: 'billOfLadingId', CERTIFICADO: 'certificateId'
    };
    const atual = { ...this.opcoes() };
    for (const doc of d.documentos ?? []) {
      const campo = porTipo[(doc.tipo ?? '').toUpperCase()];
      if (campo && doc.id && doc.numero) {
        atual[campo] = this.mesclar(atual[campo], [{ value: doc.id, nome: doc.numero }]);
      }
    }
    this.opcoes.set(atual);
  }

  salvarVinculos(): void {
    const id = this.embarqueId();
    if (!id) return;
    const v = this.form.getRawValue();
    const body: DocumentacaoInput = {
      dueId: v.dueId || null, reId: v.reId || null, invoiceId: v.invoiceId || null,
      packingListId: v.packingListId || null, billOfLadingId: v.billOfLadingId || null,
      certificateId: v.certificateId || null
    };
    this.salvando.set(true);
    this.erro.set('');
    this.api.vincularDocumentacao(id, body).subscribe({
      next: (d) => { this.detalhe.set(d); this.salvando.set(false); },
      error: (e: Error) => { this.erro.set(e.message); this.salvando.set(false); }
    });
  }

  consultarStatus(): void {
    const id = this.embarqueId();
    if (!id) return;
    this.consultando.set(true);
    this.erroStatus.set('');
    this.api.getStatusOficial(id).subscribe({
      next: (s) => { this.statusOficial.set(s); this.consultando.set(false); },
      error: (e: Error) => { this.erroStatus.set(e.message); this.consultando.set(false); }
    });
  }

  gerar(): void {
    const id = this.embarqueId();
    if (!id) return;
    this.gerando.set(true);
    this.erroGerar.set('');
    this.api.gerarDocumentos(id).subscribe({
      next: (r) => {
        this.geracao.set(r);
        this.gerando.set(false);
        this.carregar(id);
      },
      error: (e: Error) => { this.erroGerar.set(e.message); this.gerando.set(false); }
    });
  }

  private listarArquivos(id: string): void {
    this.api.listarArquivos(id).subscribe({
      next: (a) => this.arquivos.set(a),
      error: (e: Error) => this.erroAnexo.set(e.message)
    });
  }

  onArquivo(ev: Event): void {
    const id = this.embarqueId();
    const file = (ev.target as HTMLInputElement).files?.[0];
    if (!id || !file) return;
    this.erroAnexo.set('');
    if (!MIMES.includes(file.type)) { this.erroAnexo.set('Formato inválido. Envie PDF, PNG ou JPEG.'); return; }
    if (file.size > MAX_BYTES) { this.erroAnexo.set('Arquivo acima de 15MB.'); return; }
    this.enviando.set(true);
    this.api.anexarArquivo(id, this.tipoAnexo(), file).subscribe({
      next: () => { this.enviando.set(false); this.listarArquivos(id); },
      error: (e: Error) => { this.erroAnexo.set(e.message); this.enviando.set(false); }
    });
  }

  baixar(a: Arquivo): void {
    const id = this.embarqueId();
    if (!id) return;
    this.erroAnexo.set('');
    this.api.downloadArquivo(id, a.id).subscribe({
      next: (d) => window.open(d.url, '_blank', 'noopener'),
      error: (e: Error) => this.erroAnexo.set(e.message)
    });
  }

  extrair(a: Arquivo): void {
    const id = this.embarqueId();
    if (!id) return;
    this.ocrEmCurso.set(a.id);
    this.erroOcr.set('');
    this.msgOcr.set('');
    this.ocr.set(null);
    this.selecionados.set(new Set());
    this.api.executarOcr(id, a.id).subscribe({
      next: (r) => { this.ocr.set(r); this.ocrEmCurso.set(null); },
      error: (e: Error) => { this.erroOcr.set(e.message); this.ocrEmCurso.set(null); }
    });
  }

  alternar(campo: string, marcado: boolean): void {
    const s = new Set(this.selecionados());
    if (marcado) s.add(campo); else s.delete(campo);
    this.selecionados.set(s);
  }

  aplicar(): void {
    const id = this.embarqueId();
    const o = this.ocr();
    if (!id || !o || this.selecionados().size === 0) return;
    this.aplicando.set(true);
    this.erroOcr.set('');
    this.api.aplicarOcr(id, o.arquivoId, [...this.selecionados()]).subscribe({
      next: () => {
        this.aplicando.set(false);
        this.msgOcr.set('Sugestões aplicadas.');
        this.ocr.set(null);
        this.selecionados.set(new Set());
        this.carregar(id);
      },
      error: (e: Error) => { this.erroOcr.set(e.message); this.aplicando.set(false); }
    });
  }
}
