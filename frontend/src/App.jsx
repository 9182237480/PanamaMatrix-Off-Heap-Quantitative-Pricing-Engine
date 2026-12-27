import { useCallback, useEffect, useMemo, useState } from 'react';

const initialForm = {
  optionCount: '100000',
  spot: '100',
  strike: '100',
  timeToExpiry: '1',
  riskFreeRate: '0.05',
  volatility: '0.2',
  dividendYield: '0.01',
  type: 'CALL',
};

const numberFormat = new Intl.NumberFormat('en-US', { maximumFractionDigits: 4 });
const moneyFormat = new Intl.NumberFormat('en-US', {
  style: 'currency',
  currency: 'USD',
  maximumFractionDigits: 4,
});

function formatDuration(nanos) {
  if (!Number.isFinite(nanos)) return '—';
  if (nanos < 1_000_000) return `${(nanos / 1_000).toFixed(1)} μs`;
  return `${(nanos / 1_000_000).toFixed(2)} ms`;
}

function App() {
  const [form, setForm] = useState(initialForm);
  const [health, setHealth] = useState('checking');
  const [latest, setLatest] = useState(null);
  const [runs, setRuns] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const refreshHistory = useCallback(async () => {
    try {
      const response = await fetch('/api/runs?limit=8');
      if (!response.ok) throw new Error('Could not load pricing history');
      setRuns(await response.json());
    } catch {
      setHealth('offline');
    }
  }, []);

  useEffect(() => {
    let active = true;
    fetch('/api/health')
      .then((response) => {
        if (!response.ok) throw new Error('API unavailable');
        return response.json();
      })
      .then((data) => {
        if (active) setHealth(data.status === 'ok' ? 'online' : 'degraded');
      })
      .catch(() => active && setHealth('offline'));
    refreshHistory();
    return () => { active = false; };
  }, [refreshHistory]);

  const chart = useMemo(() => {
    const points = latest?.sample ?? [];
    if (points.length < 2) return null;
    const prices = points.map((point) => point.price);
    const low = Math.min(...prices);
    const high = Math.max(...prices);
    const range = Math.max(high - low, 0.0001);
    const coords = prices.map((price, index) => ({
      x: (index / (prices.length - 1)) * 720,
      y: 150 - ((price - low) / range) * 116,
    }));
    const line = coords.map((point) => `${point.x},${point.y}`).join(' ');
    const area = `0,160 ${line} 720,160`;
    return { low, high, line, area };
  }, [latest]);

  const updateField = (event) => {
    const { name, value } = event.target;
    setForm((current) => ({ ...current, [name]: value }));
  };

  const runPricing = async (event) => {
    event.preventDefault();
    setLoading(true);
    setError('');
    try {
      const payload = {
        optionCount: Number(form.optionCount),
        spot: Number(form.spot),
        strike: Number(form.strike),
        timeToExpiry: Number(form.timeToExpiry),
        riskFreeRate: Number(form.riskFreeRate),
        volatility: Number(form.volatility),
        dividendYield: Number(form.dividendYield),
        type: form.type,
      };
      const response = await fetch('/api/pricing/demo', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      });
      const data = await response.json();
      if (!response.ok) throw new Error(data.error || 'Pricing request failed');
      setLatest(data);
      setHealth('online');
      await refreshHistory();
    } catch (requestError) {
      setError(requestError.message || 'Could not connect to the pricing backend');
      setHealth('offline');
    } finally {
      setLoading(false);
    }
  };

  const run = latest?.run;
  const statusLabel = health === 'online' ? 'Engine connected' : health === 'checking' ? 'Connecting' : 'Backend offline';

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <a className="brand" href="#overview" aria-label="PanamaMatrix home">
          <span className="brand-mark"><span /><span /><span /><span /></span>
          <span className="brand-name">panama<span>matrix</span></span>
        </a>
        <div className="side-caption">WORKSPACE</div>
        <a className="side-link active" href="#overview"><span className="side-icon">◫</span>Risk cockpit</a>
        <a className="side-link" href="#pricing"><span className="side-icon">⌁</span>Pricing engine</a>
        <a className="side-link" href="#history"><span className="side-icon">◷</span>Run history</a>
        <div className="sidebar-spacer" />
        <div className="system-card">
          <div className="system-card-top"><span className={`status-dot ${health}`} />SYSTEM STATUS</div>
          <div className="system-status">{statusLabel}</div>
          <div className="system-foot">Java 22 · Panama FFM · SIMD</div>
        </div>
        <div className="sidebar-footer">QUANT PLATFORM <span>v1.0.0</span></div>
      </aside>

      <main className="main-content" id="overview">
        <header className="topbar">
          <div className="breadcrumb">Workspace <span>/</span> <strong>Risk cockpit</strong></div>
          <div className="topbar-right">
            <span className="environment"><span className="environment-dot" />LOCAL ENVIRONMENT</span>
            <div className="avatar">PM</div>
          </div>
        </header>

        <section className="page-heading">
          <div>
            <div className="eyebrow"><span className="eyebrow-line" />QUANTITATIVE PRICING</div>
            <h1>Risk cockpit<span className="heading-period">.</span></h1>
            <p>Price a portfolio, inspect the Greeks, and track every run.</p>
          </div>
          <div className={`connection-pill ${health}`}><span className={`status-dot ${health}`} />{statusLabel}</div>
        </section>

        <section className="metrics-grid" aria-label="Latest run metrics">
          <MetricCard label="PORTFOLIO VALUE" value={run ? moneyFormat.format(run.averagePrice * run.optionCount) : '—'} detail={run ? `${numberFormat.format(run.optionCount)} contracts · unit quantity` : 'Run a portfolio to calculate'} accent="blue" icon="$" />
          <MetricCard label="AVG. DELTA" value={run ? numberFormat.format(run.averageDelta) : '—'} detail="Spot sensitivity per contract" accent="violet" icon="Δ" />
          <MetricCard label="AVG. GAMMA" value={run ? numberFormat.format(run.averageGamma) : '—'} detail="Delta sensitivity per contract" accent="mint" icon="Γ" />
          <MetricCard label="ENGINE LATENCY" value={run ? formatDuration(run.elapsedNanos) : '—'} detail="Pricing kernel only" accent="amber" icon="↗" />
        </section>

        <div className="workspace-grid">
          <section className="panel pricing-panel" id="pricing">
            <div className="panel-heading">
              <div><div className="section-kicker">SIMULATION INPUT</div><h2>Run a portfolio</h2></div>
              <span className="panel-step">01 <span>/ 02</span></span>
            </div>
            <p className="panel-description">Configure a synthetic portfolio. Each contract is varied slightly around your market inputs.</p>
            <form onSubmit={runPricing}>
              <label className="field-label" htmlFor="optionCount">Portfolio size <span>UP TO 100K</span></label>
              <div className="count-control">
                <input id="optionCount" name="optionCount" type="number" min="1" max="100000" step="1" value={form.optionCount} onChange={updateField} required />
                <span>contracts</span>
              </div>
              <div className="range-wrap"><input aria-label="Portfolio size slider" type="range" min="1" max="100000" step="1" value={form.optionCount} onChange={(event) => setForm((current) => ({ ...current, optionCount: event.target.value }))} /><div><span>1</span><span>100,000</span></div></div>

              <div className="field-grid">
                <NumberField label="Spot price" name="spot" value={form.spot} onChange={updateField} prefix="$" min="0.01" step="0.01" />
                <NumberField label="Strike price" name="strike" value={form.strike} onChange={updateField} prefix="$" min="0.01" step="0.01" />
                  <NumberField label="Expiry (years)" name="timeToExpiry" value={form.timeToExpiry} onChange={updateField} min="0.0001" step="any" />
                  <NumberField label="Volatility" name="volatility" value={form.volatility} onChange={updateField} suffix="σ" min="0.0001" step="any" />
                <NumberField label="Risk-free rate" name="riskFreeRate" value={form.riskFreeRate} onChange={updateField} suffix="r" step="0.005" />
                <NumberField label="Dividend yield" name="dividendYield" value={form.dividendYield} onChange={updateField} suffix="q" step="0.005" />
              </div>

              <div className="field-label option-type-label">Option type</div>
              <div className="type-switch" role="group" aria-label="Option type">
                <button type="button" className={form.type === 'CALL' ? 'selected' : ''} onClick={() => setForm((current) => ({ ...current, type: 'CALL' }))}><span className="type-symbol">↗</span>Call</button>
                <button type="button" className={form.type === 'PUT' ? 'selected' : ''} onClick={() => setForm((current) => ({ ...current, type: 'PUT' }))}><span className="type-symbol">↘</span>Put</button>
              </div>

              {error && <div className="error-message" role="alert">{error}</div>}
              <button className="run-button" type="submit" disabled={loading || health === 'offline'}>
                {loading ? <><span className="spinner" /> Pricing portfolio…</> : <>Run pricing engine <span>→</span></>}
              </button>
              <div className="form-footnote"><span>⌁</span> Off-heap memory · 256-bit SIMD · bounded batch size</div>
            </form>
          </section>

          <div className="results-column">
            <section className="panel chart-panel">
              <div className="panel-heading chart-heading">
                <div><div className="section-kicker">PRICING OUTPUT</div><h2>Price distribution</h2></div>
                <div className="chart-legend"><span />Sample contracts</div>
              </div>
              <p className="panel-description">First {latest?.sample?.length ?? 32} contracts from the latest run</p>
              {chart ? (
                <>
                  <div className="chart-summary"><strong>{moneyFormat.format(chart.low)}</strong><span>LOW</span><span className="chart-summary-spacer" /><strong>{moneyFormat.format(chart.high)}</strong><span>HIGH</span></div>
                  <div className="chart-wrap">
                    <div className="chart-y-labels"><span>{moneyFormat.format(chart.high)}</span><span>{moneyFormat.format((chart.high + chart.low) / 2)}</span><span>{moneyFormat.format(chart.low)}</span></div>
                    <svg className="price-chart" viewBox="0 0 720 170" preserveAspectRatio="none" role="img" aria-label="Sample option prices chart">
                      <defs><linearGradient id="chartFill" x1="0" x2="0" y1="0" y2="1"><stop offset="0%" stopColor="#58a6ff" stopOpacity=".24" /><stop offset="100%" stopColor="#58a6ff" stopOpacity="0" /></linearGradient></defs>
                      <path className="chart-gridline" d="M0 40H720M0 95H720M0 150H720" />
                      <polygon points={chart.area} fill="url(#chartFill)" />
                      <polyline points={chart.line} fill="none" stroke="#58a6ff" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" />
                    </svg>
                  </div>
                  <div className="chart-x-labels"><span>Contract 01</span><span>Contract {String(latest.sample.length).padStart(2, '0')}</span></div>
                </>
              ) : (
                <div className="empty-chart"><div className="empty-chart-icon">⌁</div><strong>Your results will appear here</strong><span>Run a portfolio to see sample option prices.</span><div className="empty-chart-lines"><i /><i /><i /><i /><i /><i /><i /><i /><i /></div></div>
              )}
              {run && <div className="run-meta"><span><i className="meta-dot" />Last run</span><span>{new Date(run.createdAt).toLocaleString()}</span><span className="run-id">#{run.id.slice(0, 8)}</span></div>}
            </section>

            <section className="panel sample-panel">
              <div className="panel-heading sample-heading">
                <div><div className="section-kicker">CONTRACT-LEVEL VIEW</div><h2>Pricing sample</h2></div>
                {run && <span className="sample-count">{latest.sample.length} rows</span>}
              </div>
              <div className="table-scroll">
                <table>
                  <thead><tr><th>CONTRACT</th><th>TYPE</th><th>PRICE</th><th>DELTA</th><th>GAMMA</th></tr></thead>
                  <tbody>
                    {latest?.sample?.length ? latest.sample.slice(0, 6).map((option) => (
                      <tr key={option.index}><td className="contract-cell">OPT-{String(option.index + 1).padStart(5, '0')}</td><td><span className={`type-tag ${option.type.toLowerCase()}`}>{option.type}</span></td><td>{moneyFormat.format(option.price)}</td><td>{numberFormat.format(option.delta)}</td><td>{numberFormat.format(option.gamma)}</td></tr>
                    )) : <tr><td className="table-empty" colSpan="5">No pricing sample yet</td></tr>}
                  </tbody>
                </table>
              </div>
            </section>
          </div>
        </div>

        <section className="panel history-panel" id="history">
          <div className="panel-heading history-heading">
            <div><div className="section-kicker">PERSISTED IN H2</div><h2>Recent runs</h2></div>
            <button className="text-button" onClick={refreshHistory} type="button">Refresh <span>↻</span></button>
          </div>
          <div className="history-list">
            {runs.length ? runs.map((item) => (
              <div className="history-row" key={item.id}>
                <div className="history-symbol">{item.optionCount >= 10000 ? '▦' : '▤'}</div>
                <div className="history-details"><strong>{numberFormat.format(item.optionCount)} contracts</strong><span>{new Date(item.createdAt).toLocaleString()} · {item.id.slice(0, 8)}</span></div>
                <div className="history-value"><strong>{moneyFormat.format(item.averagePrice * item.optionCount)}</strong><span>portfolio value</span></div>
                <div className="history-latency">{formatDuration(item.elapsedNanos)}</div>
                <span className="history-arrow">↗</span>
              </div>
            )) : <div className="history-empty">No runs saved yet. Your completed pricing runs will be stored here.</div>}
          </div>
        </section>

        <footer className="page-footer"><span>PanamaMatrix <b>·</b> Quantitative pricing workspace</span><span>Black-Scholes · European options · Educational prototype</span></footer>
      </main>
    </div>
  );
}

function MetricCard({ label, value, detail, accent, icon }) {
  return <article className={`metric-card ${accent}`}><div className="metric-top"><span>{label}</span><span className="metric-icon">{icon}</span></div><strong className="metric-value">{value}</strong><span className="metric-detail">{detail}</span></article>;
}

function NumberField({ label, name, value, onChange, prefix, suffix, ...inputProps }) {
  return <label className="number-field"><span>{label}</span><div className="number-input-wrap">{prefix && <i>{prefix}</i>}<input name={name} type="number" value={value} onChange={onChange} required {...inputProps} />{suffix && <i>{suffix}</i>}</div></label>;
}

export default App;
