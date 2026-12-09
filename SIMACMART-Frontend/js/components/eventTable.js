/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: SIMACMART-Frontend/js/components/eventTable.js
 * Capa / módulo ....: Frontend SPA · Componentes Tabulares y Grilla de Nodos
 * Función ..........: Renderiza tabla real de eventos de vaciado, historial consolidado y tarjetas de nodos con estado de silencio de dispositivos
 * Requerimientos ...: RF-05, RF-06, RF-08, RF-15, RF-16
 * Calidad (RNF) ....: RNF-03 (Fidelidad)
 * Casos de uso .....: UC-05, UC-06 (Estado desactualizado), UC-08 Historial con filtros, UC-15/UC-16 Gestión de nodos
 * Reglas de negocio : RN-02 (Vaciado de la tina)
 * Patrones .........: View Component
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-05/UC-06/UC-08/UC-15)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
/**
 * Componentes de renderizado con datos reales para vaciados, historial y gestión de nodos.
 */
function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function formatFecha(iso) {
  if (!iso) return '--';
  try {
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return iso;
    return d.toLocaleString('es-PE', { hour12: false });
  } catch {
    return iso;
  }
}

export function renderVaciadosTable(eventos = [], nombreUnidad = '') {
  const tbody = document.getElementById('vaciadosTableBody');
  const countEl = document.getElementById('totalVaciadosCount');
  const totalEl = document.getElementById('totalAguaVaciada');

  const lista = Array.isArray(eventos) ? eventos : [];
  const totalLitros = lista.reduce((acc, e) => acc + Number(e.volumenLitros || 0), 0);

  if (countEl) countEl.textContent = String(lista.length);
  if (totalEl) totalEl.textContent = `${totalLitros.toFixed(1)} L`;

  if (!tbody) return;
  if (lista.length === 0) {
    tbody.innerHTML = `
      <tr>
        <td colspan="7" style="text-align:center; padding: 24px; color: var(--text-muted);">
          Sin eventos de vaciado registrados aún para esta unidad.
        </td>
      </tr>`;
    return;
  }

  tbody.innerHTML = lista.map(e => `
    <tr>
      <td><strong>EV-${escapeHtml(e.idEvento)}</strong></td>
      <td>${escapeHtml(formatFecha(e.fechaHora))}</td>
      <td>${escapeHtml(nombreUnidad || `Unidad #${e.idUnidad}`)}</td>
      <td>${Number(e.pesoAntesKg ?? 0).toFixed(2)} kg</td>
      <td>${Number(e.pesoDespuesKg ?? 0).toFixed(2)} kg</td>
      <td><span class="badge-tag badge-ok">+${Number(e.volumenLitros ?? 0).toFixed(2)} L</span></td>
      <td><span class="badge-tag badge-vaciado">${escapeHtml(e.tipo || 'vaciado')}</span></td>
    </tr>
  `).join('');
}

export function renderHistorialTable(registros = []) {
  const tbody = document.getElementById('historialTableBody');
  if (!tbody) return;

  const lista = Array.isArray(registros) ? registros : [];
  if (lista.length === 0) {
    tbody.innerHTML = `
      <tr>
        <td colspan="8" style="text-align:center; padding: 24px; color: var(--text-muted);">
          Sin lecturas registradas en el período seleccionado.
        </td>
      </tr>`;
    return;
  }

  const fmt = (v, suffix = '', dec = 1) =>
    v === null || v === undefined ? '--' : `${Number(v).toFixed(dec)}${suffix}`;

  tbody.innerHTML = lista.map(l => `
    <tr>
      <td>${escapeHtml(l.fechaHora)}</td>
      <td>${escapeHtml(l.nombreUnidad)}</td>
      <td>${fmt(l.pesoKg, '', 2)}</td>
      <td><strong>${fmt(l.litrosCaptados, '', 2)}</strong></td>
      <td>${fmt(l.humedadPct, '%', 1)}</td>
      <td>${fmt(l.temperaturaC, '°C', 1)}</td>
      <td>${fmt(l.vientoMs, '', 1)}</td>
      <td><span class="badge-tag ${l.valida ? 'badge-ok' : 'badge-vaciado'}">${l.valida ? 'Válida' : 'Anómala'}</span></td>
    </tr>
  `).join('');
}

export function renderNodesGrid(unidades = [], onDelete = null) {
  const container = document.getElementById('nodesContainer');
  if (!container) return;

  const lista = Array.isArray(unidades) ? unidades : [];
  if (lista.length === 0) {
    container.innerHTML = `
      <div class="node-card">
        <p style="color: var(--text-muted);">No hay nodos registrados o el backend no responde.</p>
      </div>`;
    return;
  }

  container.innerHTML = lista.map(n => `
    <div class="node-card">
      <div class="node-card-header">
        <h4>#${escapeHtml(n.idUnidad)} · ${escapeHtml(n.nombre)}</h4>
        <div style="display:flex; gap:6px; align-items:center;">
          <span class="badge-tag ${n.activo ? 'badge-ok' : 'badge-vaciado'}">${n.activo ? 'Activo' : 'Inactivo'}</span>
          ${typeof onDelete === 'function' ? `<button class="action-btn btn-delete-node" data-node-id="${escapeHtml(n.idUnidad)}" title="Eliminar nodo" style="padding:4px 8px; font-size:0.75rem;">🗑️</button>` : ''}
        </div>
      </div>
      <p style="font-size: 0.82rem; color: var(--text-secondary); margin-bottom: 8px;">📍 ${escapeHtml(n.localidad)}</p>
      <p style="font-size: 0.76rem; color: var(--text-muted); font-family: var(--font-mono); margin-bottom: 12px;">
        Coords: ${Number(n.latitud).toFixed(4)}, ${Number(n.longitud).toFixed(4)} · Tina: ${Number(n.capacidadTinaKg).toFixed(1)} kg
      </p>
      <div style="border-top: var(--glass-border); padding-top: 10px;">
        <small style="display:block; margin-bottom: 6px; font-weight:700;">Dispositivos Asociados (${(n.dispositivos || []).length}):</small>
        ${(n.dispositivos || []).length === 0
          ? `<div style="font-size:0.78rem; color: var(--text-muted);">Sin dispositivos registrados</div>`
          : n.dispositivos.map(d => {
              const estadoTxt = !d.ultimoReporte
                ? 'Sin reportes aún'
                : d.silenciado
                  ? `Silenciado (últ: ${d.ultimoReporte})`
                  : `Online (${d.ultimoReporte})`;
              const color = !d.ultimoReporte || d.silenciado ? 'var(--accent-amber)' : 'var(--accent-emerald)';
              return `
                <div style="display:flex; justify-content:space-between; gap:8px; font-size:0.78rem; padding:4px 0;">
                  <span><strong>${escapeHtml(d.tipo)}:</strong> ${escapeHtml(d.codigo)}</span>
                  <span style="color: ${color}; text-align:right;">${escapeHtml(estadoTxt)}</span>
                </div>`;
            }).join('')
        }
      </div>
    </div>
  `).join('');

  if (typeof onDelete === 'function') {
    container.querySelectorAll('.btn-delete-node').forEach(btn => {
      btn.addEventListener('click', () => {
        const id = Number(btn.dataset.nodeId);
        const found = lista.find(x => Number(x.idUnidad) === id);
        if (found) onDelete(found);
      });
    });
  }
}

export function renderUsuariosTable(usuarios = [], onEdit = null) {
  const tbody = document.getElementById('usuariosTableBody');
  if (!tbody) return;

  const lista = Array.isArray(usuarios) ? usuarios : [];
  if (lista.length === 0) {
    tbody.innerHTML = `
      <tr>
        <td colspan="7" style="text-align:center; padding: 24px; color: var(--text-muted);">
          No hay usuarios registrados o no tienes permisos de administrador.
        </td>
      </tr>`;
    return;
  }

  tbody.innerHTML = lista.map(u => `
    <tr>
      <td><strong>#${escapeHtml(u.id)}</strong></td>
      <td><code>${escapeHtml(u.usuario)}</code></td>
      <td>${escapeHtml(u.nombre)}</td>
      <td>${escapeHtml(u.correo)}</td>
      <td><span class="badge-tag ${u.rol === 'ADMINISTRADOR' ? 'badge-vaciado' : 'badge-ok'}">${escapeHtml(u.rol)}</span></td>
      <td><span class="badge-tag ${u.activo ? 'badge-ok' : 'badge-vaciado'}">${u.activo ? 'Activo' : 'Inactivo'}</span></td>
      <td><button class="action-btn btn-edit-user" data-user-id="${escapeHtml(u.id)}">✏️ Editar</button></td>
    </tr>
  `).join('');

  if (typeof onEdit === 'function') {
    tbody.querySelectorAll('.btn-edit-user').forEach(btn => {
      btn.addEventListener('click', () => {
        const id = Number(btn.dataset.userId);
        const found = lista.find(x => Number(x.id) === id);
        if (found) onEdit(found);
      });
    });
  }
}
