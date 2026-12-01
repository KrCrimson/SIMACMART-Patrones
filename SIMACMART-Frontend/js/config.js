/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/config.js
 * Capa / módulo ....: Frontend SPA · Configuración de Cliente
 * Función ..........: Resuelve dinámicamente la URL del backend (Render en producción / localhost en desarrollo) e intervalos de sondeo
 * Requerimientos ...: RF-06
 * Calidad (RNF) ....: RNF-06 (HTTPS en nube), RNF-09 (Portabilidad Vercel -> Render)
 * Casos de uso .....: UC-06 Ver el dashboard del día actual
 * Reglas de negocio : Transversal
 * Patrones .........: Configuration Module
 * Documento ........: Informe SRS SIMACMART (Sección 4.2 RNF-06/RNF-09)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
/**
 * SIMACMART Frontend Configuration (Local + Vercel -> Render)
 */
function resolveApiBaseUrl() {
  const fromWindow = window.SIMACMART_CONFIG?.API_BASE_URL?.trim();
  if (fromWindow) return fromWindow.replace(/\/+$/, '');

  const meta = document.querySelector('meta[name="simacmart-api-url"]')?.content?.trim();
  if (meta) return meta.replace(/\/+$/, '');

  const fromStorage = localStorage.getItem('simacmart_api_url')?.trim();
  if (fromStorage) return fromStorage.replace(/\/+$/, '');

  const host = window.location.hostname;
  if (host === 'localhost' || host === '127.0.0.1' || host === '') {
    return 'http://localhost:8080/api/v1';
  }

  return `${window.location.origin}/api/v1`;
}

export const CONFIG = {
  API_BASE_URL: resolveApiBaseUrl(),
  POLL_INTERVAL_MS: 10000,
  VERSION: '2.0.0-REAL',
  DEFAULT_NODE_ID: 1,
  KG_TO_LITERS: 1.0
};
