/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/api/client.js
 * Capa / módulo ....: Frontend SPA · Cliente HTTP / SSE
 * Función ..........: Cliente fetch unificado sin mocks con inyección de Bearer JWT, manejo de errores 401 y generador de URL SSE
 * Requerimientos ...: RF-06 al RF-17
 * Calidad (RNF) ....: RNF-03 (Fidelidad - cero datos ficticios), RNF-04 (Seguridad - rechazo 401), RNF-06 (HTTPS)
 * Casos de uso .....: UC-06 al UC-17
 * Reglas de negocio : RN-01 (Control de acceso)
 * Patrones .........: Facade HTTP, Adapter Cliente
 * Documento ........: Informe SRS SIMACMART (Sección 4.2 RNF-03/RNF-04/RNF-06)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
import { CONFIG } from '../config.js';
import { AuthStore } from '../store/authStore.js';

/**
 * Cliente HTTP real (sin fallbacks a datos mockeados).
 * Reporta con honestidad el estado de conexión con el backend (Render / Localhost).
 */
export class ApiClient {
  static isBackendOnline = false;

  static async request(endpoint, options = {}) {
    const url = `${CONFIG.API_BASE_URL}${endpoint}`;
    const token = AuthStore.getToken();

    const headers = {
      'Content-Type': 'application/json',
      'Accept': 'application/json',
      ...(token ? { 'Authorization': `Bearer ${token}` } : {}),
      ...(options.headers || {})
    };

    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), options.timeoutMs || 10000);

    try {
      const response = await fetch(url, {
        ...options,
        headers,
        signal: controller.signal
      });
      clearTimeout(timeoutId);

      this.isBackendOnline = true;
      this.updateConnectionStatus(true);

      const text = await response.text();
      let payload = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = { raw: text };
      }

      if (response.status === 401) {
        if (token && !endpoint.includes('/auth/login')) {
          AuthStore.clearSession();
        }
        const msg = payload?.error || 'Sesión no válida o expirada (401)';
        const err = new Error(msg);
        err.status = 401;
        err.payload = payload;
        throw err;
      }

      if (!response.ok) {
        const msg = payload?.error || payload?.mensaje || `HTTP ${response.status}: ${response.statusText}`;
        const err = new Error(msg);
        err.status = response.status;
        err.payload = payload;
        throw err;
      }

      return payload;
    } catch (err) {
      clearTimeout(timeoutId);
      if (!err.status) {
        this.isBackendOnline = false;
        this.updateConnectionStatus(false);
      }
      throw err;
    }
  }

  static getEventsStreamUrl(nodeId = 1) {
    const token = AuthStore.getToken();
    const params = new URLSearchParams({ idUnidad: String(nodeId) });
    if (token) params.set('token', token);
    return `${CONFIG.API_BASE_URL}/dashboard/eventos-stream?${params.toString()}`;
  }

  static updateConnectionStatus(online, motorBd = null) {
    const dot = document.getElementById('backendStatusDot');
    const text = document.getElementById('backendStatusText');
    const urlEl = document.getElementById('backendUrlDisplay');
    if (urlEl) {
      urlEl.textContent = CONFIG.API_BASE_URL.replace(/\/api\/v1$/, '');
    }
    if (dot && text) {
      if (online) {
        dot.className = 'status-dot online';
        text.textContent = motorBd ? `Conectado (${motorBd})` : 'Backend Conectado';
      } else {
        dot.className = 'status-dot offline';
        text.textContent = 'Sin conexión al backend';
      }
    }
  }
}
