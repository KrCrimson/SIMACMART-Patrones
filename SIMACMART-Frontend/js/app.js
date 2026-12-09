/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/app.js
 * Capa / módulo ....: Frontend SPA · Controlador Principal de Vistas y SSE
 * Función ..........: Orquesta navegación SPA, polling de telemetría real, stream SSE de alertas, filtros, predicción, login JWT y alta de nodos
 * Requerimientos ...: RF-06, RF-07, RF-08, RF-09, RF-11, RF-13, RF-14, RF-15
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-04 (Seguridad JWT), RNF-07 (Rendimiento <= 3s)
 * Casos de uso .....: UC-06, UC-07, UC-08, UC-09, UC-11, UC-13, UC-14, UC-15
 * Reglas de negocio : RN-01 (Acceso y gestión de nodos)
 * Patrones .........: SPA Controller, Observer Cliente (EventSource SSE)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-06..UC-15) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
import { CONFIG } from './config.js';
import { ApiClient } from './api/client.js';
import { AuthStore } from './store/authStore.js';
import { updateKpiCards } from './components/kpiCards.js';
import {
  initCharts,
  updateMainCaptacionChart,
  updateHourlyBarChart,
  updateComparativaChart,
  updatePredictionChart
} from './components/charts.js';
import { renderVaciadosTable, renderHistorialTable, renderNodesGrid, renderUsuariosTable } from './components/eventTable.js';
import { exportarDatosACSV } from './components/exportCsv.js';

let pollingTimer = null;
let eventSource = null;
let lastSyncTimestamp = Date.now();
let ultimoHistorialRegistros = [];
let unidadesCache = [];
let usuariosCache = [];
let nodoMap = null;
let nodoMarker = null;

document.addEventListener('DOMContentLoaded', async () => {
  ApiClient.updateConnectionStatus(false);
  setupNavigation();
  setupLiveClock();
  setupModals();
  setupActions();
  initCharts();

  await restoreAuthSession();
  await cargarUnidades();
  await sincronizarTodo();
  conectarSse();
  startPolling();
});

function getSelectedNodeId() {
  const raw = document.getElementById('nodeSelect')?.value;
  if (!raw) return null;
  const num = Number(raw);
  return Number.isFinite(num) && num > 0 ? num : null;
}

function getSelectedNodeName() {
  const id = getSelectedNodeId();
  if (!id) return 'Sin nodo';
  return unidadesCache.find(u => u.idUnidad === id)?.nombre || `Unidad #${id}`;
}

function isAdmin() {
  return AuthStore.getUser()?.rol === 'ADMINISTRADOR';
}

function activateRoute(route) {
  let allowedRoute = AuthStore.isAuthenticated() ? route : 'dashboard';
  if (allowedRoute === 'usuarios' && !isAdmin()) {
    allowedRoute = 'dashboard';
  }
  const navLinks = document.querySelectorAll('.sidebar-nav .nav-item');
  const panels = document.querySelectorAll('.view-panel');

  if (allowedRoute !== route && window.location.hash !== '#/dashboard') {
    window.location.hash = '#/dashboard';
  }

  navLinks.forEach(link => link.classList.toggle('active', link.dataset.route === allowedRoute));
  panels.forEach(panel => panel.classList.toggle('active', panel.id === `view-${allowedRoute}`));
  document.getElementById('sidebar')?.classList.remove('open');

  if (allowedRoute === 'prediccion') fetchPrediccion();
  if (allowedRoute === 'vaciados') fetchVaciados();
  if (allowedRoute === 'historial') fetchHistorialYComparativa();
  if (allowedRoute === 'nodos') cargarUnidades();
  if (allowedRoute === 'usuarios') cargarUsuarios();
}

/**
 * Enrutador SPA basado en hashes de URL
 */
function setupNavigation() {
  window.addEventListener('hashchange', () => {
    const route = window.location.hash.replace('#/', '') || 'dashboard';
    activateRoute(route);
  });

  const initialRoute = window.location.hash.replace('#/', '') || 'dashboard';
  activateRoute(initialRoute);

  document.getElementById('mobileMenuBtn')?.addEventListener('click', () => {
    document.getElementById('sidebar')?.classList.toggle('open');
  });
}

async function sincronizarTodo() {
  if (!getSelectedNodeId()) return;
  const tareas = [fetchDashboardData(), fetchHistorialYComparativa()];
  if (AuthStore.isAuthenticated()) {
    tareas.push(fetchVaciados(), fetchPrediccion());
  }
  await Promise.allSettled(tareas);
}

async function cargarUnidades() {
  try {
    const unidades = await ApiClient.request('/unidades');
    if (Array.isArray(unidades)) {
      unidadesCache = unidades;
      renderNodesGrid(unidades, AuthStore.isAuthenticated() ? eliminarNodo : null);
      const select = document.getElementById('nodeSelect');
      if (select) {
        if (unidades.length > 0) {
          const prev = select.value;
          select.innerHTML = unidades
            .map(u => `<option value="${u.idUnidad}">${u.nombre} (${u.localidad})</option>`)
            .join('');
          if (unidades.some(u => String(u.idUnidad) === prev)) {
            select.value = prev;
          }
        } else {
          select.innerHTML = '<option value="">Sin nodos registrados</option>';
        }
      }
    }
  } catch (err) {
    console.warn('[SIMACMART] No se pudieron cargar unidades:', err.message);
    renderNodesGrid([]);
  }
}

async function eliminarNodo(nodo) {
  if (!AuthStore.isAuthenticated()) return;
  if (!window.confirm(`¿Eliminar el nodo #${nodo.idUnidad} (${nodo.nombre})?`)) return;
  try {
    await ApiClient.request(`/unidades?idUnidad=${nodo.idUnidad}`, { method: 'DELETE' });
    await cargarUnidades();
    await sincronizarTodo();
  } catch (err) {
    window.alert(err.message || 'No se pudo eliminar el nodo.');
  }
}

async function cargarUsuarios() {
  if (!isAdmin()) return;
  try {
    const usuarios = await ApiClient.request('/auth/usuarios');
    if (Array.isArray(usuarios)) {
      usuariosCache = usuarios;
      renderUsuariosTable(usuarios, openEditUsuarioModal);
    }
  } catch (err) {
    console.warn('[SIMACMART] No se pudieron cargar usuarios:', err.message);
    renderUsuariosTable([]);
  }
}

async function fetchDashboardData() {
  const nodeId = getSelectedNodeId();
  if (!nodeId) return;
  try {
    const data = await ApiClient.request(`/dashboard/resumen?idUnidad=${nodeId}`);
    if (data) {
      updateKpiCards(data);
      lastSyncTimestamp = Date.now();
      updateSyncCounter();
    }
  } catch (err) {
    console.warn('[SIMACMART] Error obteniendo resumen:', err.message);
  }
}

async function fetchHistorialYComparativa() {
  const nodeId = getSelectedNodeId();
  if (!nodeId) return;
  const rango = document.getElementById('historialPeriodo')?.value || '7d';
  const dias = rango === '24h' ? 1 : rango === '30d' || rango === 'mes' ? 30 : 7;

  try {
    const promesas = [
      ApiClient.request(`/dashboard/historial?idUnidad=${nodeId}&modo=consolidado&rango=${encodeURIComponent(rango)}`)
    ];
    if (AuthStore.isAuthenticated()) {
      promesas.push(ApiClient.request(`/dashboard/comparativa?dias=${dias}`));
    }
    const [hist, comp] = await Promise.all(promesas);

    if (hist) {
      ultimoHistorialRegistros = hist.registros || [];
      if (AuthStore.isAuthenticated()) {
        renderHistorialTable(ultimoHistorialRegistros);
      }
      updateMainCaptacionChart(hist.seriePeso || [], hist.serieHumedad || []);
      updateHourlyBarChart(hist.tramosHorarios || []);
    }
    if (comp) {
      updateComparativaChart(comp);
    }
  } catch (err) {
    console.warn('[SIMACMART] Error obteniendo historial/comparativa:', err.message);
    ultimoHistorialRegistros = [];
    renderHistorialTable([]);
  }
}

async function fetchVaciados() {
  const nodeId = getSelectedNodeId();
  if (!nodeId || !AuthStore.isAuthenticated()) return;
  try {
    const vaciados = await ApiClient.request(`/captacion/vaciados?idUnidad=${nodeId}&limite=30`);
    renderVaciadosTable(vaciados, getSelectedNodeName());
  } catch (err) {
    console.warn('[SIMACMART] Error obteniendo vaciados:', err.message);
    renderVaciadosTable([], getSelectedNodeName());
  }
}

async function fetchPrediccion() {
  const nodeId = getSelectedNodeId();
  if (!nodeId || !AuthStore.isAuthenticated()) return;
  const estrategia = document.getElementById('selectStrategy')?.value || 'ML';
  try {
    const data = await ApiClient.request(`/prediccion/estimacion?idUnidad=${nodeId}&estrategia=${encodeURIComponent(estrategia)}`);
    if (!data) return;

    const total48El = document.getElementById('predTotal48h');
    const recEl = document.getElementById('predRecomendacion');
    const confEl = document.getElementById('predConfianza');

    if (total48El) total48El.textContent = `${Number(data.litrosTotales48h ?? 0).toFixed(1)} Litros`;
    if (recEl) recEl.textContent = data.recomendacionUso || 'Sin recomendación disponible.';
    if (confEl) confEl.textContent = `${Number(data.confianzaPct ?? 0).toFixed(1)}%`;

    updatePredictionChart(data);
  } catch (err) {
    console.warn('[SIMACMART] Error obteniendo predicción:', err.message);
  }
}

/**
 * Conexión SSE en tiempo real para alertas de salud de dispositivos (Observer)
 */
function conectarSse() {
  if (eventSource) {
    eventSource.close();
    eventSource = null;
  }
  const nodeId = getSelectedNodeId();
  if (typeof EventSource === 'undefined' || !nodeId) return;

  try {
    const url = ApiClient.getEventsStreamUrl(nodeId);
    eventSource = new EventSource(url);
    eventSource.onmessage = (ev) => {
      try {
        const msg = JSON.parse(ev.data);
        if (msg.evento === 'ALERTA') {
          cargarUnidades();
          fetchDashboardData();
        }
      } catch {
        // Ignorar latidos o mensajes no JSON
      }
    };
    eventSource.onerror = () => {
      // EventSource reintenta automáticamente
    };
  } catch (err) {
    console.warn('[SIMACMART SSE] No disponible:', err.message);
  }
}

function startPolling() {
  if (pollingTimer) clearInterval(pollingTimer);
  pollingTimer = setInterval(() => {
    fetchDashboardData();
  }, CONFIG.POLL_INTERVAL_MS);
}

function updateSyncCounter() {
  const agoEl = document.getElementById('lastSyncAgo');
  if (agoEl) {
    const secs = Math.floor((Date.now() - lastSyncTimestamp) / 1000);
    agoEl.textContent = `${secs}s`;
  }
}

function setupLiveClock() {
  const clockEl = document.getElementById('liveClock');
  setInterval(() => {
    if (clockEl) {
      clockEl.textContent = new Date().toLocaleTimeString('es-PE', { hour12: false });
    }
    updateSyncCounter();
  }, 1000);
}

function setupActions() {
  document.getElementById('manualRefreshBtn')?.addEventListener('click', () => {
    sincronizarTodo();
    cargarUnidades();
  });

  document.getElementById('quickExportBtn')?.addEventListener('click', () => {
    if (!AuthStore.isAuthenticated()) return;
    exportarDatosACSV(ultimoHistorialRegistros, `unidad_${getSelectedNodeId()}`);
  });

  document.getElementById('btnExportHistorialCsv')?.addEventListener('click', () => {
    if (!AuthStore.isAuthenticated()) return;
    exportarDatosACSV(ultimoHistorialRegistros, `historial_unidad_${getSelectedNodeId()}`);
  });

  document.getElementById('btnFiltrarHistorial')?.addEventListener('click', () => {
    fetchHistorialYComparativa();
  });

  document.getElementById('historialPeriodo')?.addEventListener('change', () => {
    fetchHistorialYComparativa();
  });

  document.getElementById('selectStrategy')?.addEventListener('change', () => {
    fetchPrediccion();
  });

  document.getElementById('nodeSelect')?.addEventListener('change', () => {
    sincronizarTodo();
    conectarSse();
  });
}

async function restoreAuthSession() {
  if (!AuthStore.isAuthenticated()) {
    renderAuthUi(null);
    return;
  }
  try {
    const me = await ApiClient.request('/auth/me');
    if (me?.exito && me.usuario) {
      AuthStore.setSession(AuthStore.getToken(), me.usuario);
      renderAuthUi(me.usuario);
    } else {
      AuthStore.clearSession();
      renderAuthUi(null);
    }
  } catch {
    AuthStore.clearSession();
    renderAuthUi(null);
  }
}

function renderAuthUi(user) {
  const authBtn = document.getElementById('authActionBtn');
  const logoutBtn = document.getElementById('logoutBtn');
  const nameEl = document.getElementById('userName');
  const roleEl = document.getElementById('userRole');
  const avatarEl = document.getElementById('userAvatar');
  const isLoggedIn = !!user;
  const adminUser = user?.rol === 'ADMINISTRADOR';

  document.querySelectorAll('[data-auth-required="true"]').forEach(el => {
    if (el.dataset.adminOnly === 'true') {
      el.style.display = adminUser ? '' : 'none';
    } else {
      el.style.display = isLoggedIn ? '' : 'none';
    }
  });
  if (logoutBtn) logoutBtn.style.display = isLoggedIn ? '' : 'none';

  if (isLoggedIn) {
    if (authBtn) authBtn.textContent = 'Cerrar Sesión';
    if (nameEl) nameEl.textContent = user.nombre || user.usuario;
    if (roleEl) roleEl.textContent = user.rol || 'OPERADOR';
    if (avatarEl) avatarEl.textContent = (user.usuario || 'US').slice(0, 2).toUpperCase();
  } else {
    if (authBtn) authBtn.textContent = 'Iniciar Sesión';
    if (nameEl) nameEl.textContent = 'Invitado (Solo lectura)';
    if (roleEl) roleEl.textContent = 'SIN SESIÓN';
    if (avatarEl) avatarEl.textContent = '--';
    activateRoute('dashboard');
  }
}

/**
 * Modales: Login JWT real y Registro de Nuevo Nodo + Dispositivos IoT
 */
function setupModals() {
  const modal = document.getElementById('loginModal');
  const authBtn = document.getElementById('authActionBtn');
  const logoutBtn = document.getElementById('logoutBtn');
  const closeBtn = document.getElementById('closeLoginModal');
  const cancelBtn = document.getElementById('cancelLoginBtn');
  const loginForm = document.getElementById('loginForm');
  const loginError = document.getElementById('loginError');

  const cerrarSesion = () => {
    AuthStore.clearSession();
    renderAuthUi(null);
    conectarSse();
  };

  authBtn?.addEventListener('click', () => {
    if (AuthStore.isAuthenticated()) {
      cerrarSesion();
    } else {
      if (loginError) loginError.style.display = 'none';
      modal?.classList.add('open');
    }
  });

  logoutBtn?.addEventListener('click', cerrarSesion);
  closeBtn?.addEventListener('click', () => modal?.classList.remove('open'));
  cancelBtn?.addEventListener('click', () => modal?.classList.remove('open'));

  loginForm?.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (loginError) loginError.style.display = 'none';
    const usuario = document.getElementById('inputUsuario').value.trim();
    const password = document.getElementById('inputPassword').value;

    try {
      const res = await ApiClient.request('/auth/login', {
        method: 'POST',
        body: JSON.stringify({ usuario, password })
      });

      if (res && res.exito && res.token) {
        AuthStore.setSession(res.token, res.usuario);
        renderAuthUi(res.usuario);
        modal?.classList.remove('open');
        sincronizarTodo();
        conectarSse();
      } else {
        throw new Error(res?.error || 'Credenciales inválidas');
      }
    } catch (err) {
      if (loginError) {
        loginError.textContent = err.message || 'No se pudo iniciar sesión.';
        loginError.style.display = 'block';
      }
    }
  });

  // Modal de Registro de Nuevo Nodo
  const nodoModal = document.getElementById('nuevoNodoModal');
  const btnNuevoNodo = document.getElementById('btnNuevoNodo');
  const closeNodoBtn = document.getElementById('closeNodoModal');
  const cancelNodoBtn = document.getElementById('cancelNodoBtn');
  const nodoForm = document.getElementById('nuevoNodoForm');
  const nodoError = document.getElementById('nodoError');
  const nodoResultado = document.getElementById('nodoResultado');

  btnNuevoNodo?.addEventListener('click', () => {
    if (!AuthStore.isAuthenticated()) {
      if (loginError) {
        loginError.textContent = 'Inicie sesión para registrar un nuevo nodo.';
        loginError.style.display = 'block';
      }
      modal?.classList.add('open');
      return;
    }
    nodoForm?.reset();
    if (nodoError) nodoError.style.display = 'none';
    if (nodoResultado) nodoResultado.style.display = 'none';
    nodoModal?.classList.add('open');
    abrirMapaSelectorNodo();
  });

  const syncMapaDesdeInputs = () => {
    const lat = parseFloat(document.getElementById('nodoLatitud')?.value);
    const lng = parseFloat(document.getElementById('nodoLongitud')?.value);
    if (nodoMap && Number.isFinite(lat) && Number.isFinite(lng) && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180) {
      fijarMarcadorNodo(lat, lng, true);
    }
  };
  document.getElementById('nodoLatitud')?.addEventListener('change', syncMapaDesdeInputs);
  document.getElementById('nodoLongitud')?.addEventListener('change', syncMapaDesdeInputs);

  closeNodoBtn?.addEventListener('click', () => nodoModal?.classList.remove('open'));
  cancelNodoBtn?.addEventListener('click', () => nodoModal?.classList.remove('open'));

  nodoForm?.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (nodoError) nodoError.style.display = 'none';
    if (nodoResultado) nodoResultado.style.display = 'none';

    const payload = {
      nombre: document.getElementById('nodoNombre').value.trim(),
      localidad: document.getElementById('nodoLocalidad').value.trim(),
      latitud: Number(document.getElementById('nodoLatitud').value),
      longitud: Number(document.getElementById('nodoLongitud').value),
      capacidadTinaKg: Number(document.getElementById('nodoCapacidad').value || 50),
      codigoBalanza: document.getElementById('nodoCodigoBalanza').value.trim(),
      codigoEstacion: document.getElementById('nodoCodigoEstacion').value.trim()
    };

    try {
      const res = await ApiClient.request('/unidades', {
        method: 'POST',
        body: JSON.stringify(payload)
      });

      await cargarUnidades();
      if (nodoResultado) {
        const keysHtml = (res.dispositivos || [])
          .map(d => `<div><strong>${d.codigo} (${d.tipo}):</strong> <code>${d.apiKey}</code></div>`)
          .join('');
        nodoResultado.innerHTML = `<strong>Nodo #${res.idUnidad} registrado.</strong>` +
          (keysHtml ? `<div style="margin-top:6px;">Guarda estas API Keys (solo se muestran una vez):${keysHtml}</div>` : '');
        nodoResultado.style.display = 'block';
      }
      nodoForm.reset();
    } catch (err) {
      if (nodoError) {
        nodoError.textContent = err.message || 'Error al registrar nodo.';
        nodoError.style.display = 'block';
      }
    }
  });

  // Modal de Creación / Edición de Usuarios (Solo ADMINISTRADOR)
  const usuarioModal = document.getElementById('usuarioModal');
  const btnNuevoUsuario = document.getElementById('btnNuevoUsuario');
  const closeUsuarioBtn = document.getElementById('closeUsuarioModal');
  const cancelUsuarioBtn = document.getElementById('cancelUsuarioBtn');
  const usuarioForm = document.getElementById('usuarioForm');
  const usuarioError = document.getElementById('usuarioError');

  btnNuevoUsuario?.addEventListener('click', () => openCreateUsuarioModal());
  closeUsuarioBtn?.addEventListener('click', () => usuarioModal?.classList.remove('open'));
  cancelUsuarioBtn?.addEventListener('click', () => usuarioModal?.classList.remove('open'));

  usuarioForm?.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (usuarioError) usuarioError.style.display = 'none';

    const idVal = document.getElementById('usrId').value.trim();
    const usuario = document.getElementById('usrUsuario').value.trim();
    const nombreCompleto = document.getElementById('usrNombre').value.trim();
    const correo = document.getElementById('usrCorreo').value.trim();
    const password = document.getElementById('usrPassword').value;
    const rol = document.getElementById('usrRol').value;
    const activo = document.getElementById('usrActivo').value === 'true';

    try {
      if (!idVal) {
        if (password.length < 6) throw new Error('La contraseña debe tener al menos 6 caracteres.');
        await ApiClient.request('/auth/registro', {
          method: 'POST',
          body: JSON.stringify({ usuario, nombreCompleto, correo, password, rol })
        });
      } else {
        const body = { idCuenta: Number(idVal), usuario, nombreCompleto, correo, rol, activo };
        if (password) body.password = password;
        const res = await ApiClient.request('/auth/usuarios', {
          method: 'PUT',
          body: JSON.stringify(body)
        });
        if (res?.token && res?.usuario) {
          AuthStore.setSession(res.token, res.usuario);
          renderAuthUi(res.usuario);
        }
      }
      usuarioModal?.classList.remove('open');
      await cargarUsuarios();
    } catch (err) {
      if (usuarioError) {
        usuarioError.textContent = err.message || 'No se pudo guardar el usuario.';
        usuarioError.style.display = 'block';
      }
    }
  });
}

function openCreateUsuarioModal() {
  const modal = document.getElementById('usuarioModal');
  const title = document.getElementById('usuarioModalTitle');
  const err = document.getElementById('usuarioError');
  const passInput = document.getElementById('usrPassword');
  const passLabel = document.getElementById('usrPasswordLabel');
  const rolSelect = document.getElementById('usrRol');
  const activoGroup = document.getElementById('usrActivoGroup');

  document.getElementById('usuarioForm')?.reset();
  document.getElementById('usrId').value = '';
  if (title) title.textContent = 'Registrar Nuevo Usuario';
  if (err) err.style.display = 'none';
  if (passInput) passInput.required = true;
  if (passLabel) passLabel.textContent = 'Contraseña (mín. 6 caracteres)';
  if (rolSelect) {
    rolSelect.disabled = false;
    rolSelect.value = 'OPERADOR';
  }
  if (activoGroup) activoGroup.style.display = 'none';
  modal?.classList.add('open');
}

function openEditUsuarioModal(u) {
  const modal = document.getElementById('usuarioModal');
  const title = document.getElementById('usuarioModalTitle');
  const err = document.getElementById('usuarioError');
  const passInput = document.getElementById('usrPassword');
  const passLabel = document.getElementById('usrPasswordLabel');
  const rolSelect = document.getElementById('usrRol');
  const activoGroup = document.getElementById('usrActivoGroup');
  const activoSelect = document.getElementById('usrActivo');
  const esAdmin = u.rol === 'ADMINISTRADOR';

  document.getElementById('usrId').value = String(u.id);
  document.getElementById('usrUsuario').value = u.usuario || '';
  document.getElementById('usrNombre').value = u.nombre || '';
  document.getElementById('usrCorreo').value = u.correo || '';
  if (passInput) {
    passInput.value = '';
    passInput.required = false;
  }
  if (passLabel) passLabel.textContent = 'Nueva Contraseña (dejar vacío para no cambiar)';
  if (rolSelect) {
    rolSelect.value = u.rol || 'OPERADOR';
    rolSelect.disabled = esAdmin;
  }
  if (activoGroup) activoGroup.style.display = '';
  if (activoSelect) {
    activoSelect.value = u.activo ? 'true' : 'false';
    activoSelect.disabled = esAdmin;
  }
  if (title) title.textContent = `Editar Usuario #${u.id}`;
  if (err) err.style.display = 'none';
  modal?.classList.add('open');
}

function abrirMapaSelectorNodo() {
  if (typeof window.L === 'undefined') return;
  const container = document.getElementById('nodoMapPicker');
  if (!container) return;

  if (!nodoMap) {
    const calle = window.L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap'
    });
    const satelite = window.L.tileLayer(
      'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}',
      { maxZoom: 19, attribution: '&copy; Esri' }
    );

    nodoMap = window.L.map(container, {
      center: [-17.95, -70.20],
      zoom: 11,
      layers: [calle]
    });
    window.L.control.layers({ Mapa: calle, Satélite: satelite }).addTo(nodoMap);

    nodoMap.on('click', (e) => {
      fijarMarcadorNodo(e.latlng.lat, e.latlng.lng, false);
    });
  } else if (nodoMarker) {
    nodoMap.removeLayer(nodoMarker);
    nodoMarker = null;
  }

  setTimeout(() => nodoMap?.invalidateSize(), 180);
}

function fijarMarcadorNodo(lat, lng, centrar = false) {
  const latInput = document.getElementById('nodoLatitud');
  const lngInput = document.getElementById('nodoLongitud');
  if (latInput) latInput.value = Number(lat).toFixed(6);
  if (lngInput) lngInput.value = Number(lng).toFixed(6);

  if (!nodoMap || typeof window.L === 'undefined') return;
  if (!nodoMarker) {
    nodoMarker = window.L.marker([lat, lng], { draggable: true }).addTo(nodoMap);
    nodoMarker.on('dragend', (ev) => {
      const pos = ev.target.getLatLng();
      if (latInput) latInput.value = pos.lat.toFixed(6);
      if (lngInput) lngInput.value = pos.lng.toFixed(6);
    });
  } else {
    nodoMarker.setLatLng([lat, lng]);
  }
  if (centrar) nodoMap.setView([lat, lng], Math.max(nodoMap.getZoom(), 14));
}
