// 화면은 서버가 그린다. 여기서는 차트, 펼치기, 삭제 확인, 입력 칸 숨기기만 다룬다.
(() => {
  const won = new Intl.NumberFormat('ko-KR');
  const compactWon = new Intl.NumberFormat('ko-KR', { notation: 'compact' });
  const charts = [];

  function drawCharts() {
    charts.splice(0).forEach(chart => chart.destroy());
    const css = getComputedStyle(document.documentElement);
    const color = name => css.getPropertyValue(name).trim();
    Chart.defaults.color = color('--ink-2');
    Chart.defaults.font.family = 'system-ui, -apple-system, "Segoe UI", sans-serif';
    Chart.defaults.animation = false;

    document.querySelectorAll('canvas[data-chart]').forEach(canvas => {
      const data = JSON.parse(document.getElementById(canvas.dataset.source).textContent);
      const config = canvas.dataset.chart === 'donut' ? donut(data, color) : bars(data, color);
      charts.push(new Chart(canvas, config));
    });
  }

  function donut(data, color) {
    const total = data.values.reduce((sum, value) => sum + value, 0);
    return {
      type: 'doughnut',
      data: {
        labels: data.labels,
        datasets: [{
          data: data.values,
          backgroundColor: data.slots.map(slot => color(`--series-${slot}`)),
          borderColor: color('--surface'),
          borderWidth: 2,
        }],
      },
      options: {
        maintainAspectRatio: false,
        cutout: '65%',
        plugins: {
          legend: { position: 'right', labels: { boxWidth: 12 } },
          tooltip: { callbacks: { label: item => `${won.format(item.raw)}원 (${(item.raw / total * 100).toFixed(1)}%)` } },
        },
      },
    };
  }

  function bars(data, color) {
    return {
      type: 'bar',
      data: {
        labels: data.labels,
        datasets: data.series.map(series => ({
          label: series.name,
          data: series.values,
          backgroundColor: color(`--series-${series.slot}`),
          borderColor: color('--surface'),
          borderWidth: data.series.length > 1 ? { top: 2 } : 0,
          borderRadius: data.series.length > 1 ? 0 : { topLeft: 4, topRight: 4 },
          maxBarThickness: 24,
        })),
      },
      options: {
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: { stacked: true, grid: { display: false }, border: { color: color('--axis') } },
          y: {
            stacked: true,
            beginAtZero: true,
            grid: { color: color('--grid') },
            border: { display: false },
            ticks: { maxTicksLimit: 6, callback: value => compactWon.format(value) },
          },
        },
        plugins: {
          legend: { display: data.series.length > 1, labels: { boxWidth: 12 } },
          tooltip: {
            filter: item => data.series.length === 1 || item.raw !== 0,
            callbacks: { label: item => `${won.format(item.raw)}원 ${item.dataset.label}` },
          },
        },
      },
    };
  }

  /** 거래 유형과 시장에 해당 없는 칸을 숨긴다. 숨긴 칸은 값을 보내지 않는다. */
  function updateForm(form) {
    const type = form.elements.type.value;
    const market = form.elements.market.value;
    form.querySelectorAll('[data-types], [data-markets]').forEach(element => {
      const shown = (!element.dataset.types || element.dataset.types.split(' ').includes(type))
        && (!element.dataset.markets || element.dataset.markets === market);
      element.hidden = !shown;
      element.querySelectorAll('input').forEach(input => { input.disabled = !shown; });
    });
  }

  document.addEventListener('change', event => {
    const form = event.target.closest('[data-transaction-form]');
    if (form) updateForm(form);
  });

  document.addEventListener('submit', event => {
    const message = event.submitter?.dataset.confirm ?? event.target.dataset.confirm;
    if (message && !window.confirm(message)) event.preventDefault();
  });

  document.addEventListener('click', event => {
    const button = event.target.closest('button.expand');
    if (!button) return;
    const open = button.getAttribute('aria-expanded') !== 'true';
    button.setAttribute('aria-expanded', open);
    button.closest('tr').nextElementSibling.hidden = !open;
  });

  document.querySelectorAll('[data-transaction-form]').forEach(updateForm);
  if (document.querySelector('canvas[data-chart]')) {
    drawCharts();
    window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', drawCharts);
  }
})();
