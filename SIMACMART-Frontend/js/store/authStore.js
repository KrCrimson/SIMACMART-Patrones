/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/store/authStore.js
 * Capa / módulo ....: Frontend SPA · Almacén de Sesión JWT
 * Función ..........: Persiste y limpia el token JWT y perfil de usuario autenticado en localStorage
 * Requerimientos ...: RF-13, RF-14
 * Calidad (RNF) ....: RNF-04 (Seguridad - control de sesión)
 * Casos de uso .....: UC-13 Iniciar sesión como Administrador, UC-14 Iniciar sesión como Usuario
 * Reglas de negocio : RN-01 (Acceso)
 * Patrones .........: Client Store
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-13/UC-14)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
/**
 * Manejo de estado de autenticación y token JWT en localStorage
 */
const TOKEN_KEY = 'simacmart_auth_token';
const USER_KEY = 'simacmart_auth_user';

export const AuthStore = {
  getToken() {
    return localStorage.getItem(TOKEN_KEY);
  },

  getUser() {
    try {
      const data = localStorage.getItem(USER_KEY);
      return data ? JSON.parse(data) : { id: 1, usuario: 'Operador Pachía', rol: 'OPERADOR' };
    } catch {
      return { id: 1, usuario: 'Operador Pachía', rol: 'OPERADOR' };
    }
  },

  setSession(token, user) {
    localStorage.setItem(TOKEN_KEY, token);
    localStorage.setItem(USER_KEY, JSON.stringify(user));
  },

  clearSession() {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(USER_KEY);
  },

  isAuthenticated() {
    return !!this.getToken();
  }
};
