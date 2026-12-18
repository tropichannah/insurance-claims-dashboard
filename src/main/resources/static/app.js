// Insurance Claims Dashboard frontend.
// Plain JavaScript + fetch against the Spring Boot REST API —
// no frameworks, so every request/response is easy to trace.

const money = new Intl.NumberFormat("en-US", {
  style: "currency", currency: "USD", maximumFractionDigits: 0
});

const STATUS_COLORS = {
  "Submitted": "#6366f1", "In Review": "#f59e0b", "Approved": "#22c55e",
  "Denied": "#ef4444", "Paid": "#14532d"
};
// Mirrors the server-side lifecycle in ClaimStatus.java. The server is
// still the source of truth and rejects illegal transitions with 409.
const NEXT_ACTIONS = {
  "Submitted": [{ status: "In Review", label: "Start review", cls: "btn-green" }],
  "In Review": [
    { status: "Approved", label: "Approve claim", cls: "btn-green", needsAmount: true },
    { status: "Denied", label: "Deny claim", cls: "btn-danger" }
  ],
  "Approved": [{ status: "Paid", label: "Mark as paid", cls: "btn-green" }],
  "Denied": [], "Paid": []
};

const $ = (id) => document.getElementById(id);

async function api(path, options) {
  const res = await fetch(path, options);
  const body = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(body.error || `Request failed (${res.status})`);
  return body;
}

function badge(status) {
  return `<span class="badge badge-${status.replace(" ", "")}">${status}</span>`;
}

function escapeHtml(text) {
  return String(text ?? "").replace(/[&<>"']/g, (c) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
  }[c]));
}

// ---------- Dashboard stats + charts ----------

async function loadStats() {
  const s = await api("/api/stats");
  $("kpiTotal").textContent = s.totalClaims;
  $("kpiPending").textContent = s.pendingReview;
  $("kpiApproval").textContent = `${s.approvalRatePercent}%`;
  $("kpiPaid").textContent = money.format(s.totalPaid);
  $("kpiAvg").textContent = money.format(s.averageClaimAmount);
  drawBarChart($("statusChart"),
    Object.keys(STATUS_COLORS).map((k) => [k, s.claimsByStatus[k] || 0]),
    (label) => STATUS_COLORS[label]);
  drawBarChart($("monthChart"),
    s.claimsByMonth.map((m) => [m.month.slice(2), m.count]),
    () => "#1b7a43");
}

/** Minimal canvas bar chart — enough for two series, zero dependencies. */
function drawBarChart(canvas, entries, colorFor) {
  const ctx = canvas.getContext("2d");
  const { width: w, height: h } = canvas;
  const pad = { left: 34, right: 10, top: 18, bottom: 34 };
  const max = Math.max(1, ...entries.map(([, v]) => v));
  const plotW = w - pad.left - pad.right;
  const plotH = h - pad.top - pad.bottom;
  const slot = plotW / entries.length;
  const barW = Math.min(46, slot * 0.62);

  ctx.clearRect(0, 0, w, h);
  ctx.font = "12px Segoe UI, system-ui, sans-serif";
  // Gridlines + y-axis labels
  for (let i = 0; i <= 4; i++) {
    const y = pad.top + plotH - (plotH * i) / 4;
    ctx.strokeStyle = "#e2e8f0";
    ctx.beginPath(); ctx.moveTo(pad.left, y); ctx.lineTo(w - pad.right, y); ctx.stroke();
    ctx.fillStyle = "#64748b"; ctx.textAlign = "right";
    ctx.fillText(Math.round((max * i) / 4), pad.left - 6, y + 4);
  }
  entries.forEach(([label, value], i) => {
    const barH = (value / max) * plotH;
    const x = pad.left + slot * i + (slot - barW) / 2;
    const y = pad.top + plotH - barH;
    ctx.fillStyle = colorFor(label);
    ctx.beginPath();
    ctx.roundRect(x, y, barW, barH, [5, 5, 0, 0]);
    ctx.fill();
    ctx.fillStyle = "#16233a"; ctx.textAlign = "center";
    ctx.fillText(value, x + barW / 2, y - 6);
    ctx.fillStyle = "#64748b";
    ctx.fillText(label, x + barW / 2, h - pad.bottom + 18);
  });
}

// ---------- Claims table ----------

async function loadClaims() {
  const params = new URLSearchParams({
    search: $("search").value.trim(),
    status: $("statusFilter").value,
    type: $("typeFilter").value
  });
  const claims = await api(`/api/claims?${params}`);
  $("resultCount").textContent = `${claims.length} claim${claims.length === 1 ? "" : "s"}`;
  $("emptyState").classList.toggle("hidden", claims.length > 0);
  $("claimsBody").innerHTML = claims.map((c) => `
    <tr data-id="${c.id}" tabindex="0">
      <td><strong>${escapeHtml(c.claimNumber)}</strong></td>
      <td>${escapeHtml(c.policyholderName)}</td>
      <td>${escapeHtml(c.claimType)}</td>
      <td>${badge(c.status)}</td>
      <td class="num">${money.format(c.amountClaimed)}</td>
      <td class="num">${c.amountApproved == null ? "—" : money.format(c.amountApproved)}</td>
      <td>${c.dateFiled}</td>
    </tr>`).join("");
  document.querySelectorAll("#claimsBody tr").forEach((row) => {
    row.addEventListener("click", () => openClaim(row.dataset.id));
    row.addEventListener("keydown", (e) => {
      if (e.key === "Enter") openClaim(row.dataset.id);
    });
  });
}

let debounce;
$("search").addEventListener("input", () => {
  clearTimeout(debounce);
  debounce = setTimeout(loadClaims, 250);
});
$("statusFilter").addEventListener("change", loadClaims);
$("typeFilter").addEventListener("change", loadClaims);

// ---------- Claim detail drawer ----------

async function openClaim(id) {
  const [claim, history] = await Promise.all([
    api(`/api/claims/${id}`), api(`/api/claims/${id}/history`)
  ]);
  const actions = NEXT_ACTIONS[claim.status] || [];
  $("drawerContent").innerHTML = `
    <h2>${escapeHtml(claim.claimNumber)} ${badge(claim.status)}</h2>
    <p class="muted">${escapeHtml(claim.description)}</p>
    <dl class="detail-grid">
      <div><dt>Policyholder</dt><dd>${escapeHtml(claim.policyholderName)}</dd></div>
      <div><dt>Policy</dt><dd>${escapeHtml(claim.policyNumber)}</dd></div>
      <div><dt>Claim type</dt><dd>${escapeHtml(claim.claimType)}</dd></div>
      <div><dt>Date filed</dt><dd>${claim.dateFiled}</dd></div>
      <div><dt>Amount claimed</dt><dd>${money.format(claim.amountClaimed)}</dd></div>
      <div><dt>Amount approved</dt><dd>${claim.amountApproved == null ? "—" : money.format(claim.amountApproved)}</dd></div>
      <div><dt>Date decided</dt><dd>${claim.dateDecided ?? "—"}</dd></div>
    </dl>
    <h3>Status history</h3>
    <ul class="timeline">
      ${history.map((h) => `
        <li>
          <strong>${h.fromStatus ? `${escapeHtml(h.fromStatus)} → ` : ""}${escapeHtml(h.toStatus)}</strong>
          <div class="when">${h.changedAt.replace("T", " ").slice(0, 16)}</div>
          ${h.note ? `<div>${escapeHtml(h.note)}</div>` : ""}
        </li>`).join("")}
    </ul>
    ${actions.length ? `
    <div class="actions">
      <h3>Next step</h3>
      ${actions.some((a) => a.needsAmount) ? `
        <label>Approved amount (USD)
          <input id="approvedAmount" type="number" min="0" step="0.01"
                 max="${claim.amountClaimed}" value="${claim.amountClaimed}">
        </label>` : ""}
      <label>Note (optional)
        <input id="statusNote" type="text" maxlength="300" placeholder="Reason for this change">
      </label>
      <p id="actionError" class="error hidden"></p>
      ${actions.map((a) => `
        <button class="btn ${a.cls}" data-status="${a.status}">${a.label}</button>`).join("")}
    </div>` : `<p class="muted">This claim is in a final state.</p>`}`;

  document.querySelectorAll(".actions button[data-status]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      btn.disabled = true;
      try {
        const amountEl = $("approvedAmount");
        await api(`/api/claims/${id}/status`, {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            status: btn.dataset.status,
            amountApproved: amountEl ? Number(amountEl.value) : null,
            note: $("statusNote").value
          })
        });
        await Promise.all([loadStats(), loadClaims()]);
        openClaim(id); // refresh drawer with the new status + history row
      } catch (err) {
        const el = $("actionError");
        el.textContent = err.message;
        el.classList.remove("hidden");
        btn.disabled = false;
      }
    });
  });
  $("drawerOverlay").classList.remove("hidden");
}

$("drawerClose").addEventListener("click", () =>
  $("drawerOverlay").classList.add("hidden"));
$("drawerOverlay").addEventListener("click", (e) => {
  if (e.target === e.currentTarget) e.currentTarget.classList.add("hidden");
});

// ---------- File a claim ----------

async function openClaimForm() {
  const policies = await api("/api/policies");
  $("policySelect").innerHTML = policies.map((p) =>
    `<option value="${p.id}">${escapeHtml(p.policyNumber)} — ${escapeHtml(p.policyholderName)} (${escapeHtml(p.productLine)})</option>`
  ).join("");
  $("formError").classList.add("hidden");
  $("modalOverlay").classList.remove("hidden");
}

$("newClaimBtn").addEventListener("click", openClaimForm);
$("cancelClaim").addEventListener("click", () =>
  $("modalOverlay").classList.add("hidden"));

$("claimForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  try {
    const created = await api("/api/claims", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        policyId: Number($("policySelect").value),
        amountClaimed: Number($("amountInput").value),
        description: $("descriptionInput").value
      })
    });
    $("modalOverlay").classList.add("hidden");
    e.target.reset();
    await Promise.all([loadStats(), loadClaims()]);
    openClaim(created.id);
  } catch (err) {
    const el = $("formError");
    el.textContent = err.message;
    el.classList.remove("hidden");
  }
});

// ---------- Initial load ----------
Promise.all([loadStats(), loadClaims()]).catch((err) => {
  document.querySelector("main").insertAdjacentHTML("afterbegin",
    `<p class="error">Could not load dashboard data: ${escapeHtml(err.message)}</p>`);
});
