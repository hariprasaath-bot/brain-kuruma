// Shared formatting. Amounts: "42.50 EUR". Dates: "17 Dec 2026, 14:05".
window.fmt = {
  money: (value) => `${Number(value).toFixed(2)} EUR`,
  date: (iso) =>
    new Date(iso).toLocaleString('en-GB', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' }),
  status: (s) => `<span class="badge status-${s.toLowerCase()}">${s.charAt(0)}${s.slice(1).toLowerCase()}</span>`,
  total: (order) => order.items.reduce((sum, i) => sum + i.quantity * i.unitPrice, 0),
};
