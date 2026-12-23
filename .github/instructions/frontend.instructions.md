---
applyTo: "file-vault-frontend/**"
---

# React frontend

Follow the frontend rules in AGENTS.md. Keep HTTP/auth logic centralized and preserve the browser-to-API contract. Use accessible controls, consistent Tailwind styling and explicit loading/error states. Keep API settings configurable and use the dependency lockfile. Validate with npm ci, npm run lint, npm run build and a browser smoke test when UI behavior changes.
