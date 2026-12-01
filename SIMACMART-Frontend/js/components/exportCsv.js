/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/components/exportCsv.js
 * Capa / módulo ....: Frontend SPA · Exportador CSV (Boundary)
 * Función ..........: Genera y descarga archivo CSV UTF-8 con las lecturas reales consultadas en el periodo filtrado
 * Requerimientos ...: RF-09
 * Calidad (RNF) ....: RNF-03 (Fidelidad de datos exportados)
 * Casos de uso .....: UC-09 Exportar datos a CSV
 * Reglas de negocio : RN-01 (Exportación por Usuario)
 * Patrones .........: Boundary Component / Exporter
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 RF-09, 5.2.3 UC-09 y 5.3.1 ExportadorCSV)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
/**
 * Utilidad de exportación de datos reales a archivo CSV (UC-09)
 */
export function exportarDatosACSV(registros = [], etiqueta = 'general') {
  const lista = Array.isArray(registros) ? registros : [];
  if (lista.length === 0) {
    alert('No hay lecturas reales registradas en este período para exportar.');
    return;
  }

  const headers = [
    'Fecha_Hora', 'Nodo_ID', 'Nodo_Nombre', 'Peso_Balanza_Kg',
    'Litros_Captados', 'Humedad_Pct', 'Temperatura_C', 'Viento_Ms', 'Radiacion_Wm2', 'Valida'
  ];

  const sanitize = (v) => {
    if (v === null || v === undefined) return '';
    const s = String(v).replace(/"/g, '""');
    return s.includes(',') ? `"${s}"` : s;
  };

  const lines = [headers.join(',')];
  for (const r of lista) {
    lines.push([
      r.fechaHora,
      r.idUnidad,
      r.nombreUnidad,
      r.pesoKg,
      r.litrosCaptados,
      r.humedadPct,
      r.temperaturaC,
      r.vientoMs,
      r.radiacionWm2,
      r.valida ? 'SI' : 'NO'
    ].map(sanitize).join(','));
  }

  const blob = new Blob(['\uFEFF' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `SIMACMART_${etiqueta}_${new Date().toISOString().slice(0, 10)}.csv`;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}
