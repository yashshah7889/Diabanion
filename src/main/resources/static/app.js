// ── Utilities ────────────────────────────────────────────────────────────────

function apiKey()  { return document.getElementById('apiKey').value.trim(); }
function userId()  { return document.getElementById('userId').value.trim(); }

function val(id)     { return document.getElementById(id).value; }
function numVal(id)  { const v = val(id); return v !== '' ? Number(v) : null; }
function boolVal(id) { return val(id) === 'true'; }

function showTab(name, btn) {
    document.querySelectorAll('.tab-panel').forEach(p => p.classList.remove('active'));
    document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
    document.getElementById('tab-' + name).classList.add('active');
    btn.classList.add('active');
    if (name === 'dashboard' && userId()) loadDashboard();
    if (name === 'night' && userId()) loadOvernightSummary();
    if (name === 'cgm' && userId()) syncCgm();
    if (name === 'bedtime' && userId()) { loadAutoAdvice(); prefillBedtimeGlucose(); }
    if (name === 'ai' && userId()) fetchCurrentGlucose();
    if (name === 'glucose')  prefillDatetime('g-time');
    if (name === 'insulin')  prefillDatetime('i-time');
    if (name === 'meal')     prefillDatetime('m-time');
    if (name === 'exercise') { prefillDatetime('ex-time'); if (userId()) loadLatestExercise(); }
}

// Show raw JSON — used for fetch/read operations and errors
function showJson(elId, result) {
    const el = document.getElementById(elId);
    el.className = 'response ' + (result.ok ? 'success' : 'error');
    el.textContent = JSON.stringify(result.data, null, 2);
}

// Show a clean success card for form submissions
function showSuccess(elId, title, fields) {
    const el = document.getElementById(elId);
    const rows = Object.entries(fields)
        .map(([k, v]) => `<span class="success-card-field"><strong>${k}:</strong> ${v}</span>`)
        .join('');
    el.className = 'success-card visible';
    el.innerHTML = `<div class="success-card-title">✓ ${title}</div><div class="success-card-fields">${rows}</div>`;
}

// Show a clean error card
function showError(elId, result) {
    const el = document.getElementById(elId);
    const msg = result.data?.message || result.data?.error || JSON.stringify(result.data);
    el.className = 'response error';
    el.textContent = msg;
}

async function api(method, path, body) {
    try {
        const opts = {
            method,
            headers: { 'Content-Type': 'application/json', 'X-Api-Key': apiKey() }
        };
        if (body) opts.body = JSON.stringify(body);
        const res  = await fetch(path, opts);
        const text = await res.text();
        const data = text ? JSON.parse(text) : null;
        return { ok: res.ok, status: res.status, data };
    } catch (err) {
        return { ok: false, status: 0, data: { error: err.message } };
    }
}

function requireUserId() {
    if (!userId()) { alert('Enter your User ID in the top bar first.'); return false; }
    return true;
}

// Format a minutes-ago number as a human string
function formatAgo(minutes) {
    if (minutes == null) return '';
    if (minutes < 2) return 'just now';
    if (minutes < 60) return `${minutes}m ago`;
    const h = Math.floor(minutes / 60);
    const m = minutes % 60;
    return m > 0 ? `${h}h ${m}m ago` : `${h}h ago`;
}

// ── Dashboard ─────────────────────────────────────────────────────────────────

async function loadDashboard() {
    if (!requireUserId()) return;
    const result = await api('GET', `/dashboard/${userId()}`);
    if (!result.ok) { showJson('res-dashboard', result); return; }

    const d = result.data;

    // Night status bar — auto-populated from CGM
    const nightBar = document.getElementById('dashboard-night-status');
    if (d.lastNightCgmAvailable) {
        let nightMsg = `📡 Last night CGM data available`;
        if (d.wakeUpGlucose != null) nightMsg += ` — Wake-up glucose: <strong>${d.wakeUpGlucose} mmol/L</strong>`;
        if (d.lastNightHadLow)  nightMsg += ` <span style="color:#dc2626;font-weight:700">⚠ Night low detected</span>`;
        if (d.lastNightHadHigh) nightMsg += ` <span style="color:#d97706;font-weight:700">⚠ Night high detected</span>`;
        nightBar.className = 'night-status-bar done';
        nightBar.innerHTML = nightMsg;
    } else {
        nightBar.className = 'night-status-bar needed';
        nightBar.innerHTML = `⚠️ No CGM data for last night — <a href="#" onclick="document.querySelector('[onclick*=night]').click();return false" style="color:inherit;font-weight:700">sync CGM</a> to see overnight data`;
    }

    // Colour helpers
    const glucoseColor = { LOW: '#dc2626', NORMAL: '#16a34a', HIGH: '#d97706' };
    const glucoseBadge = { LOW: 'badge-low', NORMAL: 'badge-normal', HIGH: 'badge-high' };
    const riskBadge    = { LOW: 'badge-normal', MODERATE: 'badge-moderate', HIGH: 'badge-high', VERY_HIGH: 'badge-very-high' };

    const glucoseCard = d.currentGlucose != null ? `
        <div class="stat-card">
            <div class="stat-card-label">🩸 Current Glucose</div>
            <div class="stat-card-value" style="color:${glucoseColor[d.glucoseStatus] || '#0f172a'}">${d.currentGlucose} mmol/L</div>
            <span class="stat-card-badge ${glucoseBadge[d.glucoseStatus] || 'badge-normal'}">${d.glucoseStatus}</span>
            <div class="stat-card-meta">${(d.glucoseTag || '').replace(/_/g, ' ')} · ${formatAgo(d.glucoseMinutesAgo)}</div>
        </div>` : `
        <div class="stat-card">
            <div class="stat-card-label">🩸 Current Glucose</div>
            <div class="stat-card-value" style="color:#94a3b8">—</div>
            <div class="stat-card-meta">No reading logged yet</div>
        </div>`;

    const insulinCard = d.insulinUnits != null ? `
        <div class="stat-card">
            <div class="stat-card-label">💉 Last Insulin</div>
            <div class="stat-card-value">${d.insulinUnits}u</div>
            <div class="stat-card-meta">${(d.insulinType || '').replace(/_/g, ' ')} · ${formatAgo(d.insulinMinutesAgo)}</div>
            ${d.iobUnits != null ? `<div class="stat-card-meta" style="color:#ea580c;font-weight:600;margin-top:4px">IOB: ${d.iobUnits}u active</div>` : ''}
        </div>` : `
        <div class="stat-card">
            <div class="stat-card-label">💉 Last Insulin</div>
            <div class="stat-card-value" style="color:#94a3b8">—</div>
            <div class="stat-card-meta">No dose logged</div>
        </div>`;

    const mealCard = d.lastMealName != null ? `
        <div class="stat-card">
            <div class="stat-card-label">🥗 Last Meal</div>
            <div class="stat-card-value" style="font-size:1rem;line-height:1.3">${d.lastMealName}</div>
            <div class="stat-card-meta">${d.lastMealCarbs != null ? d.lastMealCarbs + 'g carbs · ' : ''}${formatAgo(d.mealMinutesAgo)}</div>
        </div>` : `
        <div class="stat-card">
            <div class="stat-card-label">🥗 Last Meal</div>
            <div class="stat-card-value" style="color:#94a3b8">—</div>
            <div class="stat-card-meta">No meal logged</div>
        </div>`;

    const riskCard = `
        <div class="stat-card">
            <div class="stat-card-label">⚠️ Hypo Risk</div>
            <div class="stat-card-value" style="font-size:1.15rem">${d.hypoRiskScore}/100</div>
            <span class="stat-card-badge ${riskBadge[d.hypoRiskLevel] || 'badge-normal'}">${(d.hypoRiskLevel || 'LOW').replace('_', ' ')}</span>
            ${d.hypoPrediction ? `<div class="stat-card-meta" style="color:#b45309;font-weight:600;margin-top:4px">⚠ ${d.hypoPrediction}</div>` : ''}
            ${d.hypoRiskFactors?.length ? `<div class="stat-card-meta">${d.hypoRiskFactors.join(' · ')}</div>` : ''}
        </div>`;

    document.getElementById('dashboard-grid').innerHTML = glucoseCard + insulinCard + mealCard + riskCard;

    // DKA alert — show when glucose is persistently high
    const dkaAlert = document.getElementById('dka-alert');
    dkaAlert.style.display = (d.currentGlucose != null && d.currentGlucose > 14) ? 'block' : 'none';
}

// ── Glucose Stats (TIR, HbA1c, CV%) ──────────────────────────────────────────

async function loadStats() {
    if (!requireUserId()) return;
    const result = await api('GET', `/stats/${userId()}`);
    const section = document.getElementById('stats-section');
    const grid    = document.getElementById('stats-grid');
    const insuf   = document.getElementById('stats-insufficient');
    section.style.display = 'block';

    if (!result.ok) { grid.innerHTML = '<p style="color:#ef4444;font-size:0.85rem">Failed to load stats.</p>'; return; }

    const s = result.data;
    if (s.insufficientData) {
        grid.innerHTML = '';
        insuf.style.display = 'block';
        insuf.textContent = `Not enough readings yet (${s.readingsCount30d} logged, need at least 7). Keep logging your glucose readings.`;
        return;
    }
    insuf.style.display = 'none';

    const tirColor  = s.tirStatus === 'GOOD' ? '#16a34a' : s.tirStatus === 'NEEDS_WORK' ? '#d97706' : '#dc2626';
    const cvColor   = s.cvStatus  === 'STABLE' ? '#16a34a' : s.cvStatus === 'VARIABLE' ? '#d97706' : '#dc2626';
    const a1cColor  = s.estimatedHbA1c == null ? '#94a3b8'
                    : s.estimatedHbA1c < 7  ? '#16a34a'
                    : s.estimatedHbA1c < 8  ? '#d97706' : '#dc2626';

    const inW  = s.tirPercent       ?? 0;
    const lowW = s.timeLowPercent   ?? 0;
    const hiW  = s.timeHighPercent  ?? 0;

    grid.innerHTML = `
        <div class="stats-card">
            <div class="stats-card-label">Time in Range (30d)</div>
            <div class="stats-card-value" style="color:${tirColor}">${s.tirPercent}%</div>
            <div class="stats-tir-bar">
                <div class="tir-low" style="width:${lowW}%"></div>
                <div class="tir-in"  style="width:${inW}%"></div>
                <div class="tir-hi"  style="width:${hiW}%"></div>
            </div>
            <div class="stats-card-sub">${s.timeLowPercent}% low · ${s.timeHighPercent}% high · ${s.readingsCount30d} readings</div>
        </div>
        <div class="stats-card">
            <div class="stats-card-label">Est. HbA1c (90d)</div>
            <div class="stats-card-value" style="color:${a1cColor}">${s.estimatedHbA1c != null ? s.estimatedHbA1c + '%' : '—'}</div>
            <div class="stats-card-sub">90d avg: ${s.avgGlucose90d != null ? s.avgGlucose90d + ' mmol/L' : '—'}</div>
        </div>
        <div class="stats-card">
            <div class="stats-card-label">Glucose Variability</div>
            <div class="stats-card-value" style="color:${cvColor}">${s.cvPercent}%</div>
            <div class="stats-card-sub">CV — ${(s.cvStatus || '').replace('_', ' ')}</div>
        </div>`;
}

// ── Ketone Log ────────────────────────────────────────────────────────────────

async function logKetone() {
    if (!requireUserId()) return;
    const value = numVal('k-value');
    if (value == null) { alert('Enter a ketone value.'); return; }

    const result = await api('POST', '/ketones', {
        userId:      Number(userId()),
        ketoneValue: value,
        notes:       val('k-notes') || null,
    });

    showKetoneResult(result);
}

async function loadLatestKetone() {
    if (!requireUserId()) return;
    const result = await api('GET', `/ketones/latest/${userId()}`);
    showKetoneResult(result);
}

function showKetoneResult(result) {
    const el = document.getElementById('res-ketone');
    if (!result.ok || result.data == null) {
        el.className = 'ketone-result k-normal visible';
        el.innerHTML = '<div class="ketone-advice">No ketone readings logged yet.</div>';
        return;
    }
    const k = result.data;
    const classMap = {
        NORMAL:             'k-normal',
        SLIGHTLY_ELEVATED:  'k-slight',
        ELEVATED:           'k-elevated',
        DKA_RISK:           'k-dka',
    };
    const timeStr = new Date(k.recordedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
    el.className = `ketone-result ${classMap[k.level] || 'k-normal'} visible`;
    el.innerHTML = `
        <div class="ketone-level">${(k.level || '').replace(/_/g, ' ')}</div>
        <div class="ketone-value">${k.ketoneValue} mmol/L</div>
        <div class="ketone-advice">${k.advice}</div>
        <div class="stats-card-sub" style="margin-top:6px">Logged at ${timeStr}</div>`;
}

// ── Exercise Log ─────────────────────────────────────────────────────────────

async function logExercise() {
    if (!requireUserId()) return;
    const duration = numVal('ex-duration');
    if (!duration) { alert('Enter exercise duration in minutes.'); return; }

    const result = await api('POST', '/exercise-log', {
        userId:          Number(userId()),
        exerciseType:    val('ex-type'),
        intensityLevel:  val('ex-intensity'),
        durationMinutes: duration,
        loggedAt:        val('ex-time') || null,
        notes:           val('ex-notes') || null,
    });
    showExerciseResult(result);
}

async function loadLatestExercise() {
    if (!requireUserId()) return;
    const result = await api('GET', `/exercise-log/latest/${userId()}`);
    if (result.status === 204 || result.data == null) {
        showExerciseResult({ ok: true, status: 204, data: null });
    } else {
        showExerciseResult(result);
    }
}

function showExerciseResult(result) {
    const el = document.getElementById('res-exercise');
    if (!el) return;

    if (!result.ok) {
        el.className = 'exercise-result ex-error visible';
        el.innerHTML = `<div class="exercise-none">Error: ${result.data?.message || 'Something went wrong.'}</div>`;
        return;
    }

    if (result.data == null) {
        el.className = 'exercise-result visible';
        el.innerHTML = '<div class="exercise-none">No exercise logged yet. Log a session above.</div>';
        return;
    }

    const e = result.data;
    const riskClass = e.hypoRiskContribution >= 20 ? 'ex-high'
                    : e.hypoRiskContribution >= 10 ? 'ex-moderate'
                    : 'ex-low';

    const typeLabel = { AEROBIC: 'Aerobic', ANAEROBIC: 'Anaerobic', MIXED: 'Mixed' };
    const intensityLabel = { LOW: 'Low', MODERATE: 'Moderate', HIGH: 'High' };

    el.className = `exercise-result ${riskClass} visible`;
    el.innerHTML = `
        <div class="exercise-header">
            <span class="exercise-type-badge">${typeLabel[e.exerciseType] || e.exerciseType}</span>
            <span class="exercise-meta-pill">${intensityLabel[e.intensityLevel] || e.intensityLevel} intensity</span>
            <span class="exercise-meta-pill">${e.durationMinutes} min</span>
            <span class="exercise-meta-pill">${formatAgo(e.minutesAgo)}</span>
            ${e.hypoRiskContribution > 0 ? `<span class="exercise-risk-pill">+${e.hypoRiskContribution} pts hypo risk</span>` : ''}
        </div>
        ${e.delayedHypoWarning
            ? `<div class="exercise-warning"><strong>⚠ Overnight Hypo Warning</strong><br>${e.delayedHypoWarning}</div>`
            : `<div class="exercise-safe">✓ No significant overnight hypo risk from this session.</div>`
        }
        ${e.notes ? `<div class="exercise-notes">${e.notes}</div>` : ''}`;
}

// ── Weekly Doctor Report ──────────────────────────────────────────────────────

async function generateReport() {
    if (!requireUserId()) return;

    const btn     = document.getElementById('btn-generate-report');
    const loading = document.getElementById('report-loading');
    const output  = document.getElementById('report-output');
    const printBtn = document.getElementById('btn-print-report');

    btn.disabled = true;
    btn.textContent = 'Generating…';
    loading.style.display = 'block';
    output.style.display = 'none';

    const result = await api('GET', `/report/weekly/${userId()}`);

    btn.disabled = false;
    btn.textContent = 'Generate This Week\'s Report';
    loading.style.display = 'none';

    if (!result.ok) {
        loading.style.display = 'block';
        loading.textContent = 'Error: ' + (result.data?.message || 'Could not generate report.');
        loading.style.color = '#ef4444';
        return;
    }

    renderReport(result.data);
    output.style.display = 'block';
    printBtn.style.display = 'inline-block';
}

function renderReport(r) {
    // Header
    set('rp-name',   r.patientName || '—');
    set('rp-period', formatDate(r.reportFrom) + ' — ' + formatDate(r.reportTo));
    set('rp-date',   formatDate(r.generatedOn));

    // Glucose
    const gInsuf = document.getElementById('rp-glucose-insufficient');
    const gData  = document.getElementById('rp-glucose-data');
    if (r.insufficientGlucoseData) {
        gInsuf.style.display = 'block';
        gData.style.display  = 'none';
    } else {
        gInsuf.style.display = 'none';
        gData.style.display  = 'block';

        // TIR bar
        document.getElementById('rp-tir-below').style.width = (r.timeBelowPercent || 0) + '%';
        document.getElementById('rp-tir-in').style.width    = (r.tirPercent       || 0) + '%';
        document.getElementById('rp-tir-above').style.width = (r.timeAbovePercent || 0) + '%';

        const tirColor = r.tirPercent >= 70 ? '#16a34a' : r.tirPercent >= 50 ? '#d97706' : '#dc2626';
        const cvColor  = r.cvStatus === 'STABLE' ? '#16a34a' : r.cvStatus === 'VARIABLE' ? '#d97706' : '#dc2626';

        set('rp-avg',      (r.avgGlucose ?? '—') + ' mmol/L', tirColor);
        set('rp-tir',      (r.tirPercent  ?? '—') + '%',       tirColor);
        set('rp-below',    (r.timeBelowPercent ?? '—') + '%');
        set('rp-above',    (r.timeAbovePercent ?? '—') + '%');
        set('rp-cv',       (r.cvPercent ?? '—') + '% — ' + (r.cvStatus || '').replace('_', ' '), cvColor);
        set('rp-readings', r.totalReadings ?? '—');
        set('rp-low',      r.lowestGlucose  != null ? r.lowestGlucose  + ' mmol/L' : '—');
        set('rp-high',     r.highestGlucose != null ? r.highestGlucose + ' mmol/L' : '—');
        set('rp-hypos',    r.hypoEvents ?? 0);
        set('rp-hypers',   r.hyperEvents ?? 0);
    }

    // Overnight
    set('rp-night-checkins', (r.nightLogDaysSubmitted ?? 0) + ' / 7 days');
    set('rp-night-lows',     r.nightLowDays  ?? 0);
    set('rp-night-highs',    r.nightHighDays ?? 0);
    set('rp-wakeup',         r.avgWakeUpGlucose != null ? r.avgWakeUpGlucose + ' mmol/L' : '—');

    // Insulin
    set('rp-doses', r.totalInsulinDoses ?? 0);
    set('rp-rapid', r.avgDailyRapidUnits != null ? r.avgDailyRapidUnits + 'u / day' : '—');
    set('rp-long',  r.avgDailyLongUnits  != null ? r.avgDailyLongUnits  + 'u / day' : '—');

    // Meals
    set('rp-meals',     r.totalMealsLogged ?? 0);
    set('rp-carbs',     r.avgCarbsPerMeal  != null ? r.avgCarbsPerMeal + 'g' : '—');
    set('rp-meal-type', r.mostLoggedMealType || '—');

    // Exercise
    set('rp-ex-sessions', r.exerciseSessions ?? 0);
    set('rp-ex-mins',     r.totalExerciseMinutes ? r.totalExerciseMinutes + ' min' : '—');
    set('rp-ex-summary',  r.exerciseSummary || 'none logged');

    // Ketones
    const kSection = document.getElementById('rp-ketone-section');
    if (r.ketoneReadings > 0) {
        kSection.style.display = 'block';
        set('rp-ketones',     r.ketoneReadings);
        set('rp-ketone-high', r.highestKetone != null
            ? r.highestKetone + ' mmol/L (' + (r.highestKetoneLevel || '').replace(/_/g, ' ') + ')'
            : '—');
    } else {
        kSection.style.display = 'none';
    }

    // AI narrative
    const narr = document.getElementById('rp-narrative');
    narr.textContent = r.aiNarrative || 'AI narrative unavailable.';
}

function set(id, text, color) {
    const el = document.getElementById(id);
    if (!el) return;
    el.textContent = text ?? '—';
    if (color) el.style.color = color;
}

function formatDate(iso) {
    if (!iso) return '—';
    const d = new Date(iso + 'T00:00:00');
    return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

// ── AI advice card renderer ───────────────────────────────────────────────────

const ADVICE_META = {
    'CARB TARGET':      { icon: '🍞', theme: 'ac-blue' },
    'PROTEIN TARGET':   { icon: '🥩', theme: 'ac-purple' },
    'PRE-BOLUS NOTE':   { icon: '⏱', theme: 'ac-indigo' },
    'NUTRITION TIP':    { icon: '💡', theme: 'ac-amber' },
    'AMERICAN OPTION':  { icon: '🇺🇸', theme: 'ac-blue' },
    'INDIAN OPTION':    { icon: '🇮🇳', theme: 'ac-amber' },
    'OTHER OPTION':     { icon: '🌍', theme: 'ac-teal' },
    'EXERCISE NOTE':    { icon: '🏃', theme: 'ac-teal' },
    'EXERCISE WINDOW':  { icon: '⏰', theme: 'ac-teal' },
    'PATTERN ALERT':    { icon: '📊', theme: 'ac-gray' },
    'CARB ASSESSMENT':  { icon: '📋', theme: 'ac-blue' },
    'GLUCOSE OUTLOOK':  { icon: '📈', theme: 'ac-indigo' },
    'NEXT MEAL TIP':    { icon: '🔁', theme: 'ac-amber' },
    'SLEEP SAFETY':     { icon: '🛡️', theme: null },
    'BEDTIME SNACK':    { icon: '🌙', theme: null },
    'AMERICAN SNACK':   { icon: '🇺🇸', theme: 'ac-blue' },
    'INDIAN SNACK':     { icon: '🇮🇳', theme: 'ac-amber' },
    'OTHER SNACK':      { icon: '🌍', theme: 'ac-teal' },
    'NIGHT LOW RISK':   { icon: '⚠️', theme: null },
    'EXERCISE RISK':    { icon: '🏃', theme: null },
    'MORNING OUTLOOK':  { icon: '🌅', theme: 'ac-blue' },
};

function getAdviceMeta(key, value) {
    const meta = ADVICE_META[key];
    if (!meta) return { icon: '•', theme: 'ac-gray' };
    if (meta.theme) return meta;
    // Dynamic colour based on the safety value
    const v = (value || '').toUpperCase();
    let theme;
    if (v.startsWith('SAFE') || v.startsWith('LOW') || v.startsWith('NO SNACK') || v.startsWith('NO EXERCISE')) {
        theme = 'ac-green';
    } else if (v.startsWith('BORDERLINE') || v.startsWith('MODERATE') || v.startsWith('SNACK RECOMMENDED') || v.startsWith('ELEVATED')) {
        theme = 'ac-yellow';
    } else if (v.startsWith('RISKY') || v.startsWith('HIGH') || v.startsWith('VERY HIGH') || v.startsWith('SNACK REQUIRED')) {
        theme = 'ac-red';
    } else {
        theme = 'ac-gray';
    }
    return { icon: meta.icon, theme };
}

function renderAdviceCards(containerEl, text) {
    if (!text || !containerEl) return;
    const lines = text.trim().split('\n').filter(l => l.trim());
    const cards = lines.map(line => {
        const colonIdx = line.indexOf(': ');
        if (colonIdx === -1) return '';
        const key  = line.substring(0, colonIdx).trim();
        const rest = line.substring(colonIdx + 2).trim();
        const dashIdx = rest.indexOf(' — ');
        const value  = dashIdx !== -1 ? rest.substring(0, dashIdx).trim() : rest;
        const reason = dashIdx !== -1 ? rest.substring(dashIdx + 3).trim() : null;
        const { icon, theme } = getAdviceMeta(key, value);
        return `
            <div class="advice-card ${theme}">
                <div class="advice-card-icon">${icon}</div>
                <div class="advice-card-body">
                    <div class="advice-card-key">${key}</div>
                    <div class="advice-card-value">${value}</div>
                    ${reason ? `<div class="advice-card-reason">${reason}</div>` : ''}
                </div>
            </div>`;
    }).join('');
    containerEl.innerHTML = `<div class="advice-cards">${cards}</div>`;
}

// ── User ─────────────────────────────────────────────────────────────────────

async function createUser() {
    const body = {
        name:              val('u-name'),
        email:             val('u-email')    || null,
        weightKg:          numVal('u-weight'),
        activityLevel:     val('u-activity'),
        dietType:          val('u-diet')     || null,
        insulinToCarbRatio: numVal('u-icr') || null,
        targetGlucose:     numVal('u-tg')    || null
    };
    const result = await api('POST', '/users', body);
    if (result.ok) {
        document.getElementById('userId').value = result.data.id;
        updateUserBadge(result.data.name, result.data.id);
    }
    showJson('res-user', result);
}

async function getUser() {
    if (!requireUserId()) return;
    const result = await api('GET', `/users/${userId()}`);
    if (result.ok) updateUserBadge(result.data.name, result.data.id);
    showJson('res-user', result);
}

function updateUserBadge(name, id) {
    const badge = document.getElementById('userBadge');
    badge.textContent = `${name} (ID: ${id})`;
    badge.style.display = 'inline-block';
}

// ── Food Preferences ─────────────────────────────────────────────────────────

async function upsertPreference() {
    if (!requireUserId()) return;
    const body = {
        mealType:          val('fp-mealType'),
        preferredFoods:    val('fp-preferred')  || null,
        avoidFoods:        val('fp-avoid')       || null,
        cuisinePreference: val('fp-cuisine')     || null,
        notes:             val('fp-notes')       || null
    };
    showJson('res-prefs', await api('POST', `/users/${userId()}/food-preferences`, body));
}

async function getPreferences() {
    if (!requireUserId()) return;
    showJson('res-prefs', await api('GET', `/users/${userId()}/food-preferences`));
}

// ── Daily Status ──────────────────────────────────────────────────────────────

async function getDailyStatus() {
    if (!requireUserId()) return;
    const result = await api('GET', `/daily-status/${userId()}`);

    const card = document.getElementById('status-card');
    if (result.ok) {
        const done = result.data.nightLogDone;
        card.className = 'status-card ' + (done ? 'status-done' : 'status-needed');
        card.style.display = 'block';
        card.innerHTML = `
            <div class="status-icon">${done ? '✅' : '⚠️'}</div>
            <div class="status-text">${done ? 'Night log done' : 'Night log needed'}</div>
            <div class="status-sub">${result.data.nextStep}</div>
            <div class="status-sub" style="margin-top:6px">Date: ${result.data.today}</div>`;
    } else {
        card.style.display = 'none';
        showJson('res-daily', result);
    }
    showJson('res-daily', result);
}

// ── Overnight CGM Summary ─────────────────────────────────────────────────────

async function loadOvernightSummary() {
    if (!requireUserId()) return;
    const el = document.getElementById('overnight-result');
    el.innerHTML = '<span style="color:#94a3b8;font-size:0.85rem">Loading…</span>';

    const result = await api('GET', `/overnight-summary/${userId()}`);

    if (!result.ok) {
        el.innerHTML = `<div style="color:#ef4444;font-size:0.85rem">Error: ${result.data?.message || 'Could not load overnight data.'}</div>`;
        return;
    }

    const s = result.data;
    if (!s.hasCgmData) {
        el.innerHTML = `
            <div class="night-status-bar needed" style="border-radius:10px">
                📡 No CGM data found for last night (${s.nightDate || ''}) — window: ${s.windowDescription}<br>
                <span style="font-size:0.82rem">Sync CGM data on the CGM Live tab first, then refresh here.</span>
            </div>`;
        return;
    }

    const lowHtml  = s.hadNightLow
        ? `<span style="color:#dc2626;font-weight:700">YES${s.nightLowValue != null ? ' — lowest ' + s.nightLowValue + ' mmol/L' : ''}</span>`
        : `<span style="color:#16a34a">No</span>`;
    const highHtml = s.hadNightHigh
        ? `<span style="color:#d97706;font-weight:700">YES${s.nightHighValue != null ? ' — highest ' + s.nightHighValue + ' mmol/L' : ''}</span>`
        : `<span style="color:#16a34a">No</span>`;

    el.innerHTML = `
        <div class="night-status-bar done" style="border-radius:10px;margin-bottom:12px">
            📡 CGM data loaded for ${s.nightDate} &mdash; window: ${s.windowDescription}
        </div>
        <div class="dashboard-grid" style="margin-top:0">
            <div class="stat-card">
                <div class="stat-card-label">☀️ Wake-up Glucose</div>
                <div class="stat-card-value">${s.wakeUpGlucose != null ? s.wakeUpGlucose + ' mmol/L' : '—'}</div>
                <div class="stat-card-meta">Last CGM reading before 7:30 AM</div>
            </div>
            <div class="stat-card">
                <div class="stat-card-label">📉 Night Low (&lt;4.0)</div>
                <div class="stat-card-value" style="font-size:1rem">${lowHtml}</div>
            </div>
            <div class="stat-card">
                <div class="stat-card-label">📈 Night High (&gt;9.5)</div>
                <div class="stat-card-value" style="font-size:1rem">${highHtml}</div>
            </div>
            <div class="stat-card">
                <div class="stat-card-label">📡 CGM Readings</div>
                <div class="stat-card-value">${s.readingCount}</div>
                <div class="stat-card-meta">overnight readings recorded</div>
            </div>
        </div>`;
}

// ── Glucose Reading ───────────────────────────────────────────────────────────

function prefillDatetime(fieldId) {
    const el = document.getElementById(fieldId);
    if (!el || el.value) return;
    const now = new Date();
    const pad = n => String(n).padStart(2, '0');
    el.value = `${now.getFullYear()}-${pad(now.getMonth()+1)}-${pad(now.getDate())}T${pad(now.getHours())}:${pad(now.getMinutes())}`;
}

async function logGlucose() {
    if (!requireUserId()) return;
    const timeRaw = val('g-time');
    const body = {
        userId:       Number(userId()),
        glucoseValue: numVal('g-value'),
        readingTag:   val('g-tag'),
        readingTime:  timeRaw ? timeRaw + ':00' : null,
        notes:        val('g-notes') || null
    };
    const result = await api('POST', '/glucose-readings', body);
    if (result.ok) {
        const d = result.data;
        showSuccess('res-glucose', 'Glucose reading saved', {
            'Value':  `${d.glucoseValue} mmol/L`,
            'Status': d.glucoseStatus,
            'Tag':    (d.readingTag || '').replace(/_/g, ' '),
        });
        fetchCurrentGlucose();
    } else {
        showError('res-glucose', result);
    }
}

async function fetchCurrentGlucose() {
    if (!userId()) return;
    const valEl  = document.getElementById('ai-glucose-value');
    const metaEl = document.getElementById('ai-glucose-meta');
    if (!valEl) return;

    // Prefer CGM live data; fall back to manual entry
    const cgmResult = await api('GET', `/cgm/latest/${userId()}`);
    if (cgmResult.ok && cgmResult.status !== 204 && cgmResult.data != null) {
        const mmol = cgmResult.data;
        const status = mmol < 4.0 ? 'LOW' : mmol > 10.0 ? 'HIGH' : 'NORMAL';
        const statusColors = { LOW: '#dc2626', NORMAL: '#16a34a', HIGH: '#d97706' };
        valEl.textContent = mmol + ' mmol/L';
        valEl.style.color = statusColors[status];
        metaEl.textContent = `${status} · CGM Live · synced just now`;
        return;
    }

    // Fallback: manual reading
    const result = await api('GET', `/glucose-readings/latest/${userId()}`);
    if (result.ok && result.data && result.data.glucoseValue != null) {
        const d = result.data;
        const statusColors = { LOW: '#dc2626', NORMAL: '#16a34a', HIGH: '#d97706' };
        valEl.textContent = d.glucoseValue + ' mmol/L';
        valEl.style.color = statusColors[d.glucoseStatus] || '#1e293b';
        const t = new Date(d.readingTime);
        const pad = n => String(n).padStart(2, '0');
        const months = ['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
        const timeStr = `${pad(t.getHours())}:${pad(t.getMinutes())}, ${t.getDate()} ${months[t.getMonth()]}`;
        metaEl.textContent = `${d.glucoseStatus} · ${(d.readingTag || '').replace('_', ' ')} · logged ${timeStr}`;
    } else {
        valEl.textContent = 'No data — sync CGM first';
        valEl.style.color = '#94a3b8';
        metaEl.textContent = 'Go to CGM Live tab and click Sync';
    }
}

// ── Insulin Dose ──────────────────────────────────────────────────────────────

async function logInsulin() {
    if (!requireUserId()) return;
    const timeRaw = val('i-time');
    const body = {
        userId:      Number(userId()),
        units:       numVal('i-units'),
        insulinType: val('i-type'),
        doseTime:    timeRaw ? timeRaw + ':00' : null,
        notes:       val('i-notes') || null
    };
    const result = await api('POST', '/insulin-doses', body);
    if (result.ok) {
        const d = result.data;
        showSuccess('res-insulin', 'Insulin dose saved', {
            'Units': d.units + 'u',
            'Type':  (d.insulinType || '').replace(/_/g, ' '),
        });
    } else {
        showError('res-insulin', result);
    }
}

// ── Meal Log ──────────────────────────────────────────────────────────────────

async function logMeal() {
    if (!requireUserId()) return;
    const timeRaw = val('m-time');
    const body = {
        userId:       Number(userId()),
        mealName:     val('m-name'),
        mealType:     val('m-type'),
        mealTime:     timeRaw ? timeRaw + ':00' : null,
        carbsGrams:   numVal('m-carbs')   || null,
        proteinGrams: numVal('m-protein') || null,
        notes:        val('m-notes') || null
    };
    const result = await api('POST', '/meals', body);
    if (result.ok) {
        const d = result.data;
        showSuccess('res-meal', 'Meal logged', {
            'Meal':    d.mealName,
            'Type':    d.mealType,
            'Carbs':   d.carbsGrams != null    ? d.carbsGrams + 'g'    : '—',
            'Protein': d.proteinGrams != null  ? d.proteinGrams + 'g'  : '—',
        });
    } else {
        showError('res-meal', result);
    }
}

// ── Bedtime glucose auto-fill from CGM ───────────────────────────────────────

async function prefillBedtimeGlucose() {
    if (!userId()) return;
    const result = await api('GET', `/cgm/latest/${userId()}`);
    if (!result.ok || result.status === 204 || result.data == null) return;
    const field = document.getElementById('bt-glucose');
    if (!field.value) {
        field.value = result.data;
        field.style.borderColor = '#818cf8';
        document.getElementById('bt-autofill-notice').textContent =
            `Glucose auto-filled from CGM live data (${result.data} mmol/L). Adjust if needed.`;
        document.getElementById('bt-autofill-notice').style.display = 'block';
    }
}

// ── Auto Bedtime Advice ───────────────────────────────────────────────────────

async function loadAutoAdvice() {
    if (!userId()) return;
    const result = await api('GET', `/auto-bedtime/latest/${userId()}`);
    if (!result.ok || result.status === 204) return;

    const d = result.data;
    const section  = document.getElementById('bt-auto-section');
    const divider  = document.getElementById('bt-divider');
    const timeEl   = document.getElementById('bt-auto-time');
    const riskEl   = document.getElementById('bt-auto-risk');
    const cardsEl  = document.getElementById('bt-auto-cards');

    const ts = new Date(d.generatedAt);
    timeEl.textContent = ts.toLocaleString('en-US', { month:'short', day:'numeric', hour:'numeric', minute:'2-digit', timeZone:'America/New_York' }) + ' EST';

    if (d.hypoRiskScore != null) {
        const riskColors = {
            LOW:       { bg:'#f0fdf4', border:'#86efac', text:'#14532d' },
            MODERATE:  { bg:'#fefce8', border:'#fcd34d', text:'#713f12' },
            HIGH:      { bg:'#fff7ed', border:'#fdba74', text:'#7c2d12' },
            VERY_HIGH: { bg:'#fef2f2', border:'#fca5a5', text:'#7f1d1d' },
        };
        const c = riskColors[d.hypoRiskLevel] || riskColors.LOW;
        riskEl.style.cssText = `background:${c.bg};border-color:${c.border};color:${c.text}`;
        riskEl.textContent = `Hypo risk: ${d.hypoRiskScore}/100 — ${(d.hypoRiskLevel||'').replace('_',' ')} · Glucose at 10:30 PM: ${d.bedtimeGlucose} mmol/L`;
        riskEl.style.display = 'block';
    }

    renderAdviceCards(cardsEl, d.advice);
    section.style.display = 'block';
    divider.style.display = 'block';
}

// ── Bedtime ────────────────────────────────────────────────────────────────────

async function getBedtimeAdvice() {
    if (!requireUserId()) return;

    const btn = document.getElementById('btn-bedtime');
    btn.textContent = '⏳ Checking…';
    btn.disabled = true;

    document.getElementById('bt-advice').style.display = 'none';
    document.getElementById('bt-prediction').style.display = 'none';
    document.getElementById('res-bedtime').className = 'response';

    const logBody = {
        userId:               Number(userId()),
        bedtimeGlucose:       numVal('bt-glucose'),
        minutesSinceLastMeal: numVal('bt-mins')  || null,
        lastMealCarbs:        numVal('bt-carbs') || null,
        lastMealName:         val('bt-meal')     || null,
        notes:                val('bt-notes')    || null,
        hadAlcohol:           document.getElementById('bt-alcohol').checked || null,
    };
    const logResult = await api('POST', '/bedtime-log', logBody);
    if (!logResult.ok) {
        showJson('res-bedtime', logResult);
        btn.textContent = 'Get Sleep Advice';
        btn.disabled = false;
        return;
    }

    const log = logResult.data;
    if (log.mealAutoFilled) {
        if (!val('bt-mins')   && log.minutesSinceLastMeal != null) document.getElementById('bt-mins').value   = log.minutesSinceLastMeal;
        if (!val('bt-carbs')  && log.lastMealCarbs        != null) document.getElementById('bt-carbs').value  = log.lastMealCarbs;
        if (!val('bt-meal')   && log.lastMealName         != null) document.getElementById('bt-meal').value   = log.lastMealName;
        document.getElementById('bt-autofill-notice').style.display = 'block';
    }

    const mealDesc = val('bt-meal') || val('bt-notes') || 'Bedtime check-in';
    const aiBody = {
        userId:          Number(userId()),
        mealContext:     'BEDTIME',
        mealType:        'DINNER',
        mealDescription: mealDesc,
        notes:           val('bt-notes') || null,
    };
    const aiResult = await api('POST', '/ai-suggest', aiBody);

    btn.textContent = 'Get Sleep Advice';
    btn.disabled = false;

    if (aiResult.ok) {
        const d = aiResult.data;

        const predEl = document.getElementById('bt-prediction');
        if (d.hypoRiskScore !== undefined) {
            const riskColors = {
                LOW:       { bg: '#f0fdf4', border: '#86efac', text: '#14532d' },
                MODERATE:  { bg: '#fefce8', border: '#fcd34d', text: '#713f12' },
                HIGH:      { bg: '#fff7ed', border: '#fdba74', text: '#7c2d12' },
                VERY_HIGH: { bg: '#fef2f2', border: '#fca5a5', text: '#7f1d1d' },
            };
            const c = riskColors[d.hypoRiskLevel] || riskColors.LOW;
            predEl.style.cssText = `background:${c.bg};border-color:${c.border};color:${c.text}`;
            predEl.innerHTML = `<strong>Hypo risk score: ${d.hypoRiskScore}/100 — ${(d.hypoRiskLevel || '').replace('_',' ')}</strong>` +
                (d.hypoRiskFactors?.length ? `<div style="font-size:0.75rem;margin-top:3px">${d.hypoRiskFactors.join(' · ')}</div>` : '');
            predEl.style.display = 'block';
        }

        document.getElementById('bt-advice').style.display = 'block';
        renderAdviceCards(document.getElementById('bt-advice-cards'), d.advice);
        document.getElementById('bt-token-info').textContent =
            `Tokens: ${d.inputTokensUsed} in / ${d.outputTokensUsed} out`;
    } else {
        showJson('res-bedtime', aiResult);
    }
}

// ── CGM Live ──────────────────────────────────────────────────────────────────

async function syncCgm() {
    if (!requireUserId()) return;
    const btn = document.getElementById('btn-cgm-sync');
    btn.textContent = '⏳ Syncing…';
    btn.disabled = true;
    document.getElementById('res-cgm').className = 'response';

    const result = await api('GET', `/cgm/sync/${userId()}`);
    btn.textContent = '⬇ Sync CGM Data';
    btn.disabled = false;

    if (!result.ok) { showError('res-cgm', result); return; }

    const d = result.data;
    document.getElementById('cgm-last-sync').textContent =
        `Last synced: ${new Date().toLocaleTimeString()} — ${d.totalReadingsLast24h} readings in last 24h`;

    const summary = document.getElementById('cgm-summary');
    summary.style.display = 'grid';
    document.getElementById('cgm-stat-new').innerHTML =
        `<div class="stat-card-label">New Readings</div><div class="stat-card-value">${d.newReadingsSaved}</div><div class="stat-card-meta">saved this sync</div>`;
    document.getElementById('cgm-stat-total').innerHTML =
        `<div class="stat-card-label">Last 24h Total</div><div class="stat-card-value">${d.totalReadingsLast24h}</div><div class="stat-card-meta">~every 5 min</div>`;

    const allAvgs = (d.hourly || []).map(h => h.avgMmol).filter(v => v > 0);
    const overallAvg = allAvgs.length ? (allAvgs.reduce((a, b) => a + b, 0) / allAvgs.length).toFixed(1) : '—';
    document.getElementById('cgm-stat-range').innerHTML =
        `<div class="stat-card-label">24h Avg</div><div class="stat-card-value">${overallAvg}</div><div class="stat-card-meta">mmol/L</div>`;

    renderCgmTable(d.hourly || []);
}

function renderCgmTable(hourly) {
    const wrap = document.getElementById('cgm-table-wrap');
    const body = document.getElementById('cgm-table-body');
    if (!hourly.length) { wrap.style.display = 'none'; return; }

    const dirArrow = dir => {
        const map = { DoubleUp:'↑↑', SingleUp:'↑', FortyFiveUp:'↗', Flat:'→', FortyFiveDown:'↘', SingleDown:'↓', DoubleDown:'↓↓' };
        return map[dir] || '';
    };

    body.innerHTML = hourly.map(h => {
        const avg = h.avgMmol;
        let cls = 'cgm-range-normal';
        if (avg < 4.0)       cls = 'cgm-range-low';
        else if (avg > 10.0) cls = 'cgm-range-high';
        else if (avg > 8.0)  cls = 'cgm-range-elevated';
        return `<tr class="${cls}">
            <td>${h.label}</td>
            <td>${h.lowMmol}</td>
            <td><strong>${avg}</strong></td>
            <td>${h.highMmol}</td>
            <td>${h.count}</td>
        </tr>`;
    }).join('');
    wrap.style.display = 'block';
}

// ── AI Suggestion ─────────────────────────────────────────────────────────────

function onMealTypeChange() {
    const mealType = val('ai-mealType');
    document.getElementById('ai-timing-choice').style.display = mealType ? 'block' : 'none';
    // reset downstream selections
    document.getElementById('ai-retrieved-meal').style.display  = 'none';
    document.getElementById('ai-no-meal-warn').style.display    = 'none';
    document.getElementById('ai-desc-section').style.display    = 'none';
    document.getElementById('ai-notes-section').style.display   = 'none';
    document.getElementById('btn-ai').style.display             = 'none';
    document.getElementById('ai-context').value                 = '';
    document.getElementById('ai-desc').value                    = '';
    document.getElementById('btn-already-ate').classList.remove('active');
    document.getElementById('btn-before-eating').classList.remove('active');
}

async function chooseMealTiming(choice) {
    if (!requireUserId()) return;
    const mealType = val('ai-mealType');
    if (!mealType) return;

    document.getElementById('btn-already-ate').classList.toggle('active', choice === 'already_ate');
    document.getElementById('btn-before-eating').classList.toggle('active', choice === 'before_eating');

    document.getElementById('ai-retrieved-meal').style.display = 'none';
    document.getElementById('ai-no-meal-warn').style.display   = 'none';
    document.getElementById('ai-desc-section').style.display   = 'none';
    document.getElementById('ai-desc').value                   = '';

    const label = mealType.charAt(0) + mealType.slice(1).toLowerCase();

    if (choice === 'before_eating') {
        document.getElementById('ai-context').value = 'PRE_MEAL';
        document.getElementById('ai-desc-section').style.display  = 'block';
        document.getElementById('ai-notes-section').style.display = 'block';
        document.getElementById('btn-ai').style.display           = 'block';
    } else {
        // already ate — look up today's logged meal for this type
        document.getElementById('ai-context').value = 'POST_MEAL';
        const result = await api('GET', `/meals/today/${userId()}/${mealType}`);

        if (result.ok) {
            const m = result.data;
            const timeStr = new Date(m.mealTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
            const carbsStr   = m.carbsGrams   != null ? `${m.carbsGrams}g carbs`   : null;
            const proteinStr = m.proteinGrams != null ? `${m.proteinGrams}g protein` : null;
            const metaParts  = [carbsStr, proteinStr].filter(Boolean);
            document.getElementById('ai-retrieved-meal').innerHTML = `
                <div class="rm-label">Logged ${label} found</div>
                <div class="rm-name">${m.mealName}</div>
                <div class="rm-meta">
                    ${metaParts.length ? `<span>${metaParts.join(' · ')}</span>` : ''}
                    <span>Logged at ${timeStr}</span>
                </div>`;
            document.getElementById('ai-retrieved-meal').style.display = 'block';
            // pre-fill description so the AI gets the meal details
            document.getElementById('ai-desc').value = m.mealName +
                (metaParts.length ? ` (${metaParts.join(', ')})` : '');
        } else {
            // no meal logged today — ask user to enter it manually
            document.getElementById('ai-no-meal-warn').textContent =
                `No ${label} logged today. Enter what you ate below:`;
            document.getElementById('ai-no-meal-warn').style.display = 'block';
            document.getElementById('ai-desc-section').style.display = 'block';
            document.getElementById('ai-desc').placeholder = `Describe your ${label.toLowerCase()}...`;
        }

        document.getElementById('ai-notes-section').style.display = 'block';
        document.getElementById('btn-ai').style.display           = 'block';
    }
}

async function getAiSuggestion() {
    if (!requireUserId()) return;

    const context = val('ai-context');
    if (!context) {
        alert('Please select a meal type and whether you already ate or are about to eat.');
        return;
    }

    const btn = document.getElementById('btn-ai');
    btn.textContent = '⏳ Thinking...';
    btn.disabled = true;

    document.getElementById('ai-advice').style.display = 'none';
    document.getElementById('hypo-risk-badge').style.display = 'none';
    document.getElementById('exercise-alert').style.display = 'none';
    document.getElementById('res-ai-error').className = 'response';

    const body = {
        userId:          Number(userId()),
        mealContext:     context,
        mealType:        val('ai-mealType'),
        mealDescription: val('ai-desc'),
        notes:           val('ai-notes') || null
    };

    const result = await api('POST', '/ai-suggest', body);

    btn.textContent = 'Get AI Advice';
    btn.disabled = false;

    if (result.ok) {
        const d = result.data;

        // Hypo risk badge
        const badge = document.getElementById('hypo-risk-badge');
        const riskColors = {
            'LOW':       { bg: '#f0fdf4', border: '#86efac', text: '#14532d', dot: '#22c55e' },
            'MODERATE':  { bg: '#fefce8', border: '#fcd34d', text: '#713f12', dot: '#eab308' },
            'HIGH':      { bg: '#fff7ed', border: '#fdba74', text: '#7c2d12', dot: '#f97316' },
            'VERY_HIGH': { bg: '#fef2f2', border: '#fca5a5', text: '#7f1d1d', dot: '#ef4444' },
        };
        const c = riskColors[d.hypoRiskLevel] || riskColors['LOW'];
        badge.style.cssText = `background:${c.bg};border:1px solid ${c.border};color:${c.text}`;
        const factorsHtml = d.hypoRiskFactors && d.hypoRiskFactors.length
            ? `<div class="risk-factors">${d.hypoRiskFactors.join(' · ')}</div>` : '';
        badge.innerHTML = `
            <span class="risk-dot" style="background:${c.dot}"></span>
            <div>
                <strong>HYPO RISK: ${d.hypoRiskScore}/100 — ${(d.hypoRiskLevel || '').replace('_', ' ')}</strong>
                ${factorsHtml}
            </div>`;
        badge.style.display = 'flex';

        // Exercise alert
        const alertEl = document.getElementById('exercise-alert');
        if (d.exerciseAlert) {
            alertEl.textContent = d.exerciseAlert;
            alertEl.style.display = 'block';
        }

        // Hypo prediction
        const predEl = document.getElementById('hypo-prediction');
        if (predEl) {
            if (d.hypoPrediction) {
                const isUrgent = d.hypoPrediction.startsWith('URGENT');
                predEl.textContent = '⚠ ' + d.hypoPrediction;
                predEl.style.background  = isUrgent ? '#fef2f2' : '#fff7ed';
                predEl.style.borderColor = isUrgent ? '#fca5a5' : '#fdba74';
                predEl.style.color       = isUrgent ? '#7f1d1d' : '#7c2d12';
                predEl.style.display = 'block';
            } else {
                predEl.style.display = 'none';
            }
        }

        // AI advice cards
        const adviceEl = document.getElementById('ai-advice');
        adviceEl.style.display = 'block';
        renderAdviceCards(document.getElementById('ai-advice-cards'), d.advice);
        document.getElementById('ai-token-info').textContent =
            `Tokens: ${d.inputTokensUsed} in / ${d.outputTokensUsed} out`;
    } else {
        showJson('res-ai-error', result);
    }
}
