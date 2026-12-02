import { Injectable, Provider } from '@angular/core';
import { DateAdapter, MAT_DATE_FORMATS, NativeDateAdapter } from '@angular/material/core';

/** NativeDateAdapter que também aceita digitação dd/mm/aaaa (ou dd/mm/aa, dd-mm-aaaa). */
@Injectable()
export class PtBrDateAdapter extends NativeDateAdapter {
  override parse(value: unknown, parseFormat?: unknown): Date | null {
    if (typeof value === 'string') {
      const t = value.trim();
      if (!t) return null;
      const m = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{2}|\d{4})$/.exec(t);
      if (m) {
        const day = Number(m[1]);
        const month = Number(m[2]);
        let year = Number(m[3]);
        if (m[3].length === 2) year += 2000;
        const d = new Date(year, month - 1, day);
        const ok = d.getFullYear() === year && d.getMonth() === month - 1 && d.getDate() === day;
        return ok ? d : this.invalid();
      }
      return this.invalid();
    }
    return super.parse(value, parseFormat);
  }
}

export const PT_BR_DATE_FORMATS = {
  parse: { dateInput: null },
  display: {
    dateInput: { day: '2-digit', month: '2-digit', year: 'numeric' },
    monthYearLabel: { year: 'numeric', month: 'short' },
    dateA11yLabel: { year: 'numeric', month: 'long', day: 'numeric' },
    monthYearA11yLabel: { year: 'numeric', month: 'long' }
  }
};

/** Providers para componentes com `mat-datepicker`: clique abre o calendário e digitar dd/mm/aaaa funciona. */
export const PT_BR_DATE_PROVIDERS: Provider[] = [
  { provide: DateAdapter, useClass: PtBrDateAdapter },
  { provide: MAT_DATE_FORMATS, useValue: PT_BR_DATE_FORMATS }
];
