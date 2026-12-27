'use strict';

(async () => {
  const form = SC.$('#login');
  const message = SC.$('#message');
  const bouton = SC.$('#submit');

  function afficher(texte, kind) {
    message.textContent = texte;
    message.className = 'alert ' + (kind === 'info' ? 'alert-info' : 'alert-error');
  }

  function accueil(user) {
    location.replace(user.role === 'ADMIN' ? 'admin.html' : 'salles.html');
  }

  if (new URLSearchParams(location.search).has('expire')) {
    afficher('Votre session a expiré. Reconnectez-vous.', 'info');
  }

  // Déjà connecté : on passe directement à l'application
  if (SC.token()) {
    try {
      const user = await fetch('/api/me', { headers: { Authorization: 'Bearer ' + SC.token() } });
      if (user.ok) { accueil(await user.json()); return; }
    } catch { /* on reste sur la page de connexion */ }
    SC.setToken(null);
  }

  form.addEventListener('submit', async e => {
    e.preventDefault();
    const email = form.email.value.trim();
    const password = form.password.value;
    if (!email || !password) {
      afficher("L'e-mail et le mot de passe sont obligatoires.");
      (email ? form.password : form.email).focus();
      return;
    }
    bouton.disabled = true;
    bouton.textContent = 'Connexion…';
    try {
      const res = await fetch('/api/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ email, password }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        afficher(data.error || 'Connexion impossible (' + res.status + ').');
        form.password.select();
        return;
      }
      SC.setToken(data.token);
      const me = await SC.api('/api/me');
      accueil(me);
    } catch {
      afficher('Serveur injoignable. Vérifiez votre connexion puis réessayez.');
    } finally {
      bouton.disabled = false;
      bouton.textContent = 'Se connecter';
    }
  });
})();
