/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/components/kpiCards.js
 * Capa / módulo ....: Frontend SPA · Tarjetas KPI (PanelEstado)
 * Función ..........: Actualiza los indicadores en vivo (litros hoy, peso de balanza, humedad, temperatura, viento, radiación y rocío) desde datos reales
 * Requerimientos ...: RF-06
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-07 (Rendimiento)
 * Casos de uso .....: UC-06 Ver el dashboard del día actual
 * Reglas de negocio : RN-02 (Conteo de vaciados)
 * Patrones .........: Boundary Component (PanelEstado)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 RF-06, 5.2.3 UC-06 y 5.3.1 PanelEstado)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
import { ApiClient } from '../api/client.js';

/**
 * Componente reactivo para actualizar tarjetas KPI exclusivamente con datos reales del backend.
 */
export function updateKpiCards(data) {
  if (!data) return;

  const setVal = (id, val, decimals = null) => {
    const el = document.getElementById(id);
    if (!el) return;
    if (val === undefined || val === null || Number.isNaN(Number(val))) {
      el.textContent = '--';
    } else if (decimals !== null) {
      el.textContent = Number(val).toFixed(decimals);
    } else {
      el.textContent = String(val);
    }
  };

  if (data.motorBd) {
    ApiClient.updateConnectionStatus(true, data.motorBd);
  }

  const litrosHoy = data.captacionLitrosHoy ?? data.litrosHoy;
  const peso = data.pesoActualKg ?? data.pesoActualBalanzaKg;
  const capacidad = Number(data.capacidadTinaKg || 50.0);

  setVal('kpiLitrosHoy', litrosHoy, 2);
  setVal('kpiPesoBalanza', peso, 2);
  setVal('kpiHumedad', data.humedadPct, 1);
  setVal('kpiTemp', data.temperaturaC, 1);
  setVal('kpiViento', data.vientoMs, 1);
  setVal('kpiRadiacion', data.radiacionWm2, 0);
  setVal('kpiRocio', data.puntoRocioC !== null && data.puntoRocioC !== undefined ? `${Number(data.puntoRocioC).toFixed(1)} °C` : '-- °C');

  const capEl = document.getElementById('tinaCapacity');
  if (capEl) capEl.textContent = `${capacidad.toFixed(1)} kg`;

  if (peso !== null && peso !== undefined && capacidad > 0) {
    const ocupacion = Math.min(100, Math.max(0, (Number(peso) / capacidad) * 100)).toFixed(0);
    setVal('tinaPct', `${ocupacion}%`);
  } else {
    setVal('tinaPct', '--%');
  }

  // Estado real de captación hoy
  const trendEl = document.getElementById('kpiTrend');
  if (trendEl) {
    if (data.tieneDatosBalanza) {
      const vac = data.vaciadosRegistrados || 0;
      trendEl.innerHTML = `<span>● Telemetría activa</span> · ${vac} vaciado(s) registrados`;
      trendEl.className = 'kpi-trend positive';
    } else {
      trendEl.innerHTML = `<span>Esperando primera lectura de balanza</span>`;
      trendEl.className = 'kpi-trend';
    }
  }

  // Condición real de niebla según humedad de estación
  const condEl = document.getElementById('nieblaCondition');
  if (condEl) {
    if (data.humedadPct === null || data.humedadPct === undefined) {
      condEl.textContent = 'Sin lecturas recientes de estación meteorológica';
      condEl.style.color = 'var(--text-muted)';
    } else if (data.humedadPct >= 90) {
      condEl.textContent = '🌫️ Niebla densa activa (condensación alta)';
      condEl.style.color = 'var(--accent-cyan)';
    } else if (data.humedadPct >= 75) {
      condEl.textContent = 'Condición moderada para niebla';
      condEl.style.color = 'var(--text-muted)';
    } else {
      condEl.textContent = 'Ambiente seco / Niebla dispersa';
      condEl.style.color = 'var(--accent-amber)';
    }
  }

  const solarEl = document.getElementById('solarCover');
  if (solarEl) {
    if (data.radiacionWm2 === null || data.radiacionWm2 === undefined) {
      solarEl.textContent = 'Sin lectura solar';
    } else if (data.radiacionWm2 < 50) {
      solarEl.textContent = 'Nocturno / Cobertura densa';
    } else if (data.radiacionWm2 < 350) {
      solarEl.textContent = 'Cobertura nubosa moderada';
    } else {
      solarEl.textContent = 'Alta irradiancia solar';
    }
  }
}
