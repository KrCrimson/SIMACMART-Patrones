/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/env.js
 * Capa / módulo ....: Frontend SPA · Variables de Entorno de Despliegue
 * Función ..........: Define window.SIMACMART_CONFIG.API_BASE_URL para apuntar el sitio estático en Vercel al backend en Render
 * Requerimientos ...: RF-06
 * Calidad (RNF) ....: RNF-06 (HTTPS), RNF-09 (Portabilidad nube gratuita)
 * Casos de uso .....: UC-06 Ver el dashboard del día actual
 * Reglas de negocio : Transversal
 * Patrones .........: Environment Config
 * Documento ........: Informe SRS SIMACMART (Sección 4.2 RNF-09)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
/**
 * Configuración de entorno para despliegue en Vercel (o servidor estático).
 * Para producción (Vercel -> Render), reemplaza API_BASE_URL por la URL de tu servicio en Render,
 * por ejemplo: 'https://simacmart-backend.onrender.com/api/v1'
 */
window.SIMACMART_CONFIG = window.SIMACMART_CONFIG || {
  API_BASE_URL: 'https://simacmart-backend.onrender.com/api/v1'
};
