// Orders list: GET /api/orders
async function loadOrders() {
  const body = document.getElementById('orders');
  try {
    const res = await fetch(`${window.ORDERS_API}/orders`);
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const orders = await res.json();
    if (!orders.length) {
      body.innerHTML = '<tr><td colspan="5" class="empty">No orders yet.</td></tr>';
      return;
    }
    body.innerHTML = orders
      .map(
        (o) => `<tr>
          <td class="mono"><a href="order.html?id=${o.id}">#${o.id}</a></td>
          <td>${o.customer}</td>
          <td>${fmt.status(o.status)}</td>
          <td>${fmt.date(o.createdAt)}</td>
          <td class="num">${fmt.money(fmt.total(o))}</td>
        </tr>`,
      )
      .join('');
  } catch (e) {
    document.getElementById('error').hidden = false;
    document.getElementById('error').textContent = `Could not load orders (${e.message}).`;
  }
}
loadOrders();
