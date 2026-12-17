// Order details: GET /api/orders/{id}, POST /api/orders/{id}/pay
const id = new URLSearchParams(location.search).get('id');

function render(order) {
  document.getElementById('title').textContent = `Order #${order.id}`;
  document.getElementById('crumb-id').textContent = `#${order.id}`;
  document.getElementById('customer').textContent = order.customer;
  document.getElementById('status').innerHTML = fmt.status(order.status);
  document.getElementById('created').textContent = fmt.date(order.createdAt);
  document.getElementById('total').textContent = fmt.money(fmt.total(order));
  document.getElementById('items').innerHTML = order.items
    .map(
      (i) => `<tr>
        <td class="mono">${i.sku}</td>
        <td class="num">${i.quantity}</td>
        <td class="num">${fmt.money(i.unitPrice)}</td>
        <td class="num">${fmt.money(i.quantity * i.unitPrice)}</td>
      </tr>`,
    )
    .join('');
  document.getElementById('pay').disabled = order.status !== 'NEW';
}

function showError(message) {
  const el = document.getElementById('error');
  el.hidden = false;
  el.textContent = message;
}

async function load() {
  const res = await fetch(`${window.ORDERS_API}/orders/${id}`);
  if (res.status === 404) return showError(`Order #${id} does not exist.`);
  render(await res.json());
}

document.getElementById('pay').addEventListener('click', async () => {
  const res = await fetch(`${window.ORDERS_API}/orders/${id}/pay`, { method: 'POST' });
  if (!res.ok) return showError('The order could not be paid. Only new orders can be paid.');
  render(await res.json());
  const ok = document.getElementById('success');
  ok.hidden = false;
  ok.textContent = 'Payment recorded.';
});

load().catch((e) => showError(`Could not load the order (${e.message}).`));
