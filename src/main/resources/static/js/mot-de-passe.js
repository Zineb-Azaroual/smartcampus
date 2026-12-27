'use strict';

/* Sans jeton dans l'adresse : demande du lien. Avec #jeton (lien reçu par e-mail) : choix du nouveau mot de passe. */
(() => {
  const demande = SC.$('#demande');
  const nouveau = SC.$('#nouveau');
  const jeton = location.hash.slice(1);

  function afficher(zone, texte, kind = 'error') {
    zone.classList.remove('alert-ok', 'alert-error');
    zone.classList.add('alert-' + kind);
    SC.signaler(zone, texte);
  }

  /** Bloque le bouton pendant l'envoi et affiche l'erreur éventuelle. Renvoie true si tout s'est bien passé. */
  async function envoyer(form, zone, path, body) {
    const bouton = form.querySelector('button[type="submit"]');
    try {
      await SC.occupe(bouton, () => SC.api(path, { method: 'POST', body }));
      return true;
    } catch (e) {
      afficher(zone, e.message);
      return false;
    }
  }

  // Un lien ouvert dans un onglet déjà sur cette page ne change que le « # » : on recharge.
  addEventListener('hashchange', () => { if (location.hash.length > 1) location.reload(); });

  if (jeton) {
    history.replaceState(null, '', location.pathname); // le jeton ne reste pas dans l'historique
    document.title = 'Nouveau mot de passe · SmartCampus';
    SC.$('#titre').textContent = 'Nouveau mot de passe';
    SC.$('#intro').textContent = 'Choisissez le mot de passe de votre compte.';
    demande.classList.add('hidden');
    nouveau.classList.remove('hidden');
    nouveau.mdp.focus();
  }

  demande.addEventListener('submit', async e => {
    e.preventDefault();
    const zone = SC.$('#message-demande');
    const email = demande.email.value.trim();
    if (!email) { afficher(zone, 'Indiquez votre e-mail.'); demande.email.focus(); return; }
    if (await envoyer(demande, zone, '/api/mot-de-passe/oubli', { email })) {
      afficher(zone, 'Si un compte actif existe avec cet e-mail, un lien vient de lui être envoyé. Il est valable 30 minutes. '
        + 'Rien reçu ? Vérifiez les courriers indésirables, puis réessayez dans une minute.', 'ok');
    }
  });

  nouveau.addEventListener('submit', async e => {
    e.preventDefault();
    const zone = SC.$('#message-nouveau');
    const erreur = SC.verifierNouveau(nouveau.mdp.value, nouveau.mdp2.value);
    if (erreur) { afficher(zone, erreur); return; }
    if (await envoyer(nouveau, zone, '/api/mot-de-passe/reinitialisation', { jeton, nouveau: nouveau.mdp.value })) {
      SC.setToken(null);
      location.replace('index.html?motdepasse=1');
    }
  });
})();
