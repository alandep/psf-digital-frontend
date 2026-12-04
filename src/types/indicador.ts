/**
 * Indicador opcional do backend (record `Indicador<T>`): valor real ou Sem_Dados com o motivo.
 * Nunca carrega valor estimado quando `semDados` é true.
 */
export interface Indicador<T> {
  valor: T | null;
  semDados: boolean;
  motivo: string | null;
}
