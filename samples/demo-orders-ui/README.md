# demo-orders-ui

Back-office screens for `demo-orders-service`: the orders list and the order details page.
Plain HTML, CSS and JavaScript, no build step.

- `index.html`: orders list
- `order.html?id=<id>`: order details, with the Pay action
- `css/tokens.css`: design tokens (colours, type, spacing, radius). Use these, never raw values.
- `css/components.css`: shared components: app header, page header, card, button, table, status badge, alert, empty state
- `js/config.js`: the service URL (default `http://localhost:8081/api`)

Run it with `npm start` (http://localhost:4300) while the service runs.

## Conventions

- One status badge per order status: `.badge.status-new`, `.status-paid`, `.status-shipped`, `.status-delivered`.
- Actions on a record sit in the page header, right-aligned; the primary action uses `.btn.btn-primary`.
- Amounts are shown with two decimals and the currency code after the number (`42.50 EUR`).
- Dates are shown as `17 Dec 2026, 14:05`.
