'use strict';

(async () => {
  const form = SC.$('#login');
  const message = SC.$('#message');
  const bouton = SC.$('#submit');
  const togglePwd = SC.$('#toggle-pwd');

  if (togglePwd) {
    const EYE_OPEN = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z"/><circle cx="12" cy="12" r="3"/></svg>';
    const EYE_OFF = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9.88 9.88a3 3 0 1 0 4.24 4.24"/><path d="M10.73 5.08A10.43 10.43 0 0 1 12 5c7 0 10 7 10 7a13.16 13.16 0 0 1-1.67 2.68"/><path d="M6.61 6.61A13.526 13.526 0 0 0 2 12s3 7 10 7a9.74 9.74 0 0 0 5.39-1.61"/><line x1="2" x2="22" y1="2" y2="22"/></svg>';
    togglePwd.addEventListener('click', () => {
      const visible = form.password.type === 'text';
      form.password.type = visible ? 'password' : 'text';
      togglePwd.setAttribute('aria-label', visible ? 'Afficher le mot de passe' : 'Masquer le mot de passe');
      togglePwd.replaceChildren(SC.svgIcon(visible ? EYE_OPEN : EYE_OFF));
    });
  }

  function afficher(texte, kind = 'error') {
    message.classList.remove('alert-info', 'alert-error');
    message.classList.add('alert-' + kind);
    SC.signaler(message, texte);
  }

  function accueil(user) {
    SC.setUtilisateur(user); // la page suivante s'affiche sans attendre
    location.replace(user.role === 'ADMIN' ? 'admin.html' : 'salles.html');
  }

  if (new URLSearchParams(location.search).has('expire')) {
    afficher('Votre session a expiré. Reconnectez-vous.', 'info');
  }

  if (new URLSearchParams(location.search).has('motdepasse')) {
    afficher('Votre mot de passe est enregistré. Connectez-vous.', 'info');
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
    try {
      await SC.occupe(bouton, () => connecter(email, password));
    } catch {
      afficher('Serveur injoignable. Vérifiez votre connexion puis réessayez.');
    }
  });

  async function connecter(email, password) {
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
    accueil(await SC.api('/api/me'));
  }
})();
