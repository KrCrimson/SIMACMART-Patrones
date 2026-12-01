/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/components/charts.js
 * Capa / módulo ....: Frontend SPA · Visualización Chart.js
 * Función ..........: Renderiza gráficos en vivo de peso/humedad, captación horaria, comparativa entre nodos y proyección de 7 días desde el backend
 * Requerimientos ...: RF-06, RF-07, RF-08, RF-11
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-07 (Rendimiento <= 3s)
 * Casos de uso .....: UC-06 Ver dashboard, UC-07 Gráficos comparativos entre nodos, UC-08 Historial, UC-11 Estimación
 * Reglas de negocio : RN-05 (Visualización de predicción)
 * Patrones .........: View Component (Chart.js)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-06/UC-07/UC-08/UC-11)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
/**
 * Gestión de gráficos interactivos con Chart.js alimentados 100% desde el backend (cero arrays mock).
 */
let captacionChartInstance = null;
let hourlyBarChartInstance = null;
let comparativaChartInstance = null;
let predictionChartInstance = null;

if (window.Chart) {
  Chart.defaults.color = 'hsl(215, 20%, 75%)';
  Chart.defaults.font.family = "'Plus Jakarta Sans', sans-serif";
  Chart.defaults.plugins.tooltip.backgroundColor = 'hsl(222, 45%, 10%)';
  Chart.defaults.plugins.tooltip.borderColor = 'hsla(220, 30%, 45%, 0.3)';
  Chart.defaults.plugins.tooltip.borderWidth = 1;
  Chart.defaults.plugins.tooltip.padding = 10;
}

export function initCharts() {
  initMainCaptacionChart();
  initHourlyBarChart();
  initComparativaChart();
  initPredictionChart();
}

function initMainCaptacionChart() {
  const ctx = document.getElementById('captacionChart')?.getContext('2d');
  if (!ctx) return;

  captacionChartInstance = new Chart(ctx, {
    type: 'line',
    data: {
      labels: [],
      datasets: [
        {
          label: 'Peso Tina (kg)',
          data: [],
          borderColor: '#f7b928',
          backgroundColor: 'rgba(247, 185, 40, 0.10)',
          fill: true,
          tension: 0.25,
          yAxisID: 'yLitros',
          borderWidth: 2.5,
          pointRadius: 3
        },
        {
          label: 'Humedad Relativa (%)',
          data: [],
          borderColor: '#0fe3ff',
          tension: 0.3,
          yAxisID: 'yHumedad',
          borderWidth: 2,
          pointRadius: 2
        }
      ]
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { display: false } },
      scales: {
        x: { grid: { color: 'rgba(255, 255, 255, 0.05)' } },
        yLitros: {
          type: 'linear',
          position: 'left',
          min: 0,
          title: { display: true, text: 'Peso (kg)' },
          grid: { color: 'rgba(255, 255, 255, 0.05)' }
        },
        yHumedad: {
          type: 'linear',
          position: 'right',
          min: 0,
          max: 100,
          title: { display: true, text: 'Humedad (%)' },
          grid: { drawOnChartArea: false }
        }
      }
    }
  });
}

export function updateMainCaptacionChart(seriePeso = [], serieHumedad = []) {
  if (!captacionChartInstance) return;
  const labelsSet = new Set([
    ...seriePeso.map(p => p.fechaHora),
    ...serieHumedad.map(p => p.fechaHora)
  ]);
  const labels = Array.from(labelsSet).sort();
  const mapPeso = new Map(seriePeso.map(p => [p.fechaHora, p.valor]));
  const mapHum = new Map(serieHumedad.map(p => [p.fechaHora, p.valor]));

  captacionChartInstance.data.labels = labels;
  captacionChartInstance.data.datasets[0].data = labels.map(l => mapPeso.has(l) ? mapPeso.get(l) : null);
  captacionChartInstance.data.datasets[1].data = labels.map(l => mapHum.has(l) ? mapHum.get(l) : null);
  captacionChartInstance.update();
}

function initHourlyBarChart() {
  const ctx = document.getElementById('hourlyBarChart')?.getContext('2d');
  if (!ctx) return;

  hourlyBarChartInstance = new Chart(ctx, {
    type: 'bar',
    data: {
      labels: ['00-02', '02-04', '04-06', '06-08', '08-10', '10-12', '12-14', '14-16', '16-18', '18-20', '20-22', '22-24'],
      datasets: [{
        label: 'Litros por tramo',
        data: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
        backgroundColor: 'rgba(30, 203, 135, 0.65)',
        borderColor: '#1ecb87',
        borderWidth: 1,
        borderRadius: 6
      }]
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { display: false } },
      scales: {
        x: { grid: { display: false } },
        y: {
          beginAtZero: true,
          title: { display: true, text: 'Litros (L)' },
          grid: { color: 'rgba(255, 255, 255, 0.05)' }
        }
      }
    }
  });
}

export function updateHourlyBarChart(tramos = []) {
  if (!hourlyBarChartInstance || !Array.isArray(tramos) || tramos.length === 0) return;
  hourlyBarChartInstance.data.labels = tramos.map(t => t.etiqueta);
  hourlyBarChartInstance.data.datasets[0].data = tramos.map(t => t.litros);
  hourlyBarChartInstance.update();
}

function initComparativaChart() {
  const ctx = document.getElementById('comparativaChart')?.getContext('2d');
  if (!ctx) return;

  comparativaChartInstance = new Chart(ctx, {
    type: 'bar',
    data: {
      labels: [],
      datasets: []
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      scales: {
        x: { grid: { color: 'rgba(255, 255, 255, 0.05)' } },
        y: {
          beginAtZero: true,
          title: { display: true, text: 'Litros Totales por Día' },
          grid: { color: 'rgba(255, 255, 255, 0.05)' }
        }
      }
    }
  });
}

const PALETA_NODOS = [
  'rgba(15, 227, 255, 0.72)',
  'rgba(160, 102, 255, 0.72)',
  'rgba(30, 203, 135, 0.72)',
  'rgba(247, 185, 40, 0.72)'
];

export function updateComparativaChart(comparativa) {
  if (!comparativaChartInstance || !comparativa) return;
  comparativaChartInstance.data.labels = comparativa.etiquetas || [];
  comparativaChartInstance.data.datasets = (comparativa.series || []).map((s, idx) => ({
    label: s.nombreUnidad,
    data: s.valores || [],
    backgroundColor: PALETA_NODOS[idx % PALETA_NODOS.length],
    borderRadius: 6
  }));
  comparativaChartInstance.update();
}

function initPredictionChart() {
  const ctx = document.getElementById('predictionChart')?.getContext('2d');
  if (!ctx) return;

  predictionChartInstance = new Chart(ctx, {
    type: 'line',
    data: {
      labels: [],
      datasets: [
        {
          label: 'Captación Estimada (Litros)',
          data: [],
          borderColor: '#a066ff',
          backgroundColor: 'rgba(160, 102, 255, 0.15)',
          fill: true,
          tension: 0.35,
          borderWidth: 3,
          pointRadius: 4
        }
      ]
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      scales: {
        x: { grid: { color: 'rgba(255, 255, 255, 0.05)' } },
        y: {
          beginAtZero: true,
          title: { display: true, text: 'Litros Proyectados' },
          grid: { color: 'rgba(255, 255, 255, 0.05)' }
        }
      }
    }
  });
}

export function updatePredictionChart(estimacion) {
  if (!predictionChartInstance || !estimacion) return;
  const puntos = estimacion.proyeccion || [];
  predictionChartInstance.data.labels = puntos.map(p => `${p.dia} (${p.fecha})`);
  predictionChartInstance.data.datasets[0].data = puntos.map(p => p.litrosEstimados);
  predictionChartInstance.update();
}
