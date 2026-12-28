/*
 * SmartCampus — assistant IA flottant.
 * Les messages du serveur sont toujours insérés comme texte (textContent), jamais en HTML.
 */
'use strict';

(() => {
  const { el, api } = SC;
  const MAX_MESSAGE = 4000;
  const ICON_CHAT = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/></svg>';
  const ICON_CLOSE = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>';
  const ICON_NEW = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/></svg>';
  const ICON_SEND = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><line x1="22" y1="2" x2="11" y2="13"/><polygon points="22 2 15 22 11 13 2 9 22 2"/></svg>';

  let monte = false;
  let utilisateur = null;
  let racine = null;
  let panneau = null;
  let boutonLauncher = null;
  let boutonNouvelle = null;
  let zoneMessages = null;
  let zoneErreur = null;
  let champ = null;
  let boutonEnvoyer = null;

  let conversationId = null;
  let messages = [];
  let historiqueCharge = false;
  let chargementHistorique = false;
  let envoiEnCours = false;
  let messageEnAttente = null;
  let avertissement = null;
  let generation = 0;

  // ---------------------------------------------------------------- stockage de la conversation
  function cleStockage(idUtilisateur) {
    return 'smartcampus.chat.conversationId.' + idUtilisateur;
  }

  function lireId(idUtilisateur) {
    if (idUtilisateur === null || idUtilisateur === undefined) return null;
    try { return sessionStorage.getItem(cleStockage(idUtilisateur)) || null; } catch { return null; }
  }

  function ecrireId(idUtilisateur, id) {
    if (idUtilisateur === null || idUtilisateur === undefined) return;
    try {
      if (id) sessionStorage.setItem(cleStockage(idUtilisateur), id);
      else sessionStorage.removeItem(cleStockage(idUtilisateur));
    } catch { /* stockage indisponible : la conversation reste locale à la page */ }
  }

  function oublierConversation() {
    conversationId = null;
    if (utilisateur) ecrireId(utilisateur.id, null);
  }

  // ---------------------------------------------------------------- erreurs
  function classerErreur(e) {
    const statut = e && typeof e.status === 'number' ? e.status : null;
    const generique = statut === 400
      ? 'Message invalide. Vérifiez le contenu et la longueur (4000 caractères maximum).'
      : statut === 404
        ? 'Conversation introuvable.'
        : statut === 429
          ? 'Le service IA est temporairement limité. Réessayez dans quelques instants.'
          : statut === 502
            ? 'Le service IA a rencontré une erreur. Réessayez dans un instant.'
            : statut === 503
              ? "Le service IA est momentanément indisponible."
              : statut === 504
                ? "Le service IA n'a pas répondu à temps. Réessayez dans un instant."
                : statut === 0
                  ? 'Serveur injoignable. Vérifiez votre connexion puis réessayez.'
                  : 'Une erreur est survenue. Réessayez dans un instant.';
    return e && typeof e.message === 'string' && e.message.trim() ? e.message : generique;
  }

  function afficherErreur(message, reessayer) {
    if (!zoneErreur) return;
    zoneErreur.replaceChildren(el('span', {}, message));
    if (typeof reessayer === 'function') {
      zoneErreur.append(el('button', {
        class: 'btn btn-sm chat-retry',
        type: 'button',
        onclick: () => { effacerErreur(); reessayer(); },
      }, 'Réessayer'));
    }
    zoneErreur.classList.remove('hidden');
  }

  function effacerErreur() {
    if (!zoneErreur) return;
    zoneErreur.replaceChildren();
    zoneErreur.classList.add('hidden');
  }

  // ---------------------------------------------------------------- rendu
  function bulleMessage(m) {
    const estUtilisateur = m.role === 'user';
    return el('div', {
      class: 'chat-msg ' + (estUtilisateur ? 'chat-msg-user' : 'chat-msg-assistant'),
    },
      el('span', { class: 'sr-only' }, estUtilisateur ? 'Vous : ' : 'Assistant : '),
      el('div', { class: 'chat-bubble' }, m.content));
  }

  function dessinerMessages() {
    if (!zoneMessages) return;
    const noeuds = [];

    if (chargementHistorique) {
      noeuds.push(el('div', { class: 'chat-state' },
        el('span', { class: 'loading' }, 'Chargement de la conversation…')));
    } else if (!messages.length && !messageEnAttente) {
      if (avertissement) noeuds.push(el('div', { class: 'chat-notice' }, avertissement));
      noeuds.push(el('div', { class: 'chat-welcome' },
        el('div', { class: 'chat-welcome-icon' }, SC.svgIcon(ICON_CHAT)),
        el('strong', {}, 'Comment puis-je vous aider ?'),
        el('p', {}, "Posez votre question à l'assistant SmartCampus. Il peut répondre à vos questions et consulter certaines données du campus en temps réel.")));
    } else {
      if (avertissement) noeuds.push(el('div', { class: 'chat-notice' }, avertissement));
      messages.forEach(m => noeuds.push(bulleMessage(m)));
    }

    if (messageEnAttente) {
      noeuds.push(el('div', { class: 'chat-msg chat-msg-user' },
        el('span', { class: 'sr-only' }, 'Vous : '),
        el('div', { class: 'chat-bubble' }, messageEnAttente)));
      noeuds.push(el('div', { class: 'chat-msg chat-msg-assistant' },
        el('span', { class: 'sr-only' }, 'Assistant : '),
        el('div', { class: 'chat-bubble chat-typing' },
          el('span', { class: 'loading' }, 'Réponse en cours…'))));
    }

    zoneMessages.replaceChildren(...noeuds);
    zoneMessages.scrollTop = zoneMessages.scrollHeight;
  }

  function majComposer() {
    const occupe = envoiEnCours || chargementHistorique;
    if (boutonEnvoyer) boutonEnvoyer.disabled = occupe;
    if (boutonNouvelle) boutonNouvelle.disabled = occupe;
    if (champ) champ.disabled = chargementHistorique;
    if (panneau) panneau.setAttribute('aria-busy', String(occupe));
  }

  function focusChamp() {
    if (!champ || champ.disabled || !panneau || panneau.classList.contains('hidden')) return;
    window.setTimeout(() => {
      if (champ && !champ.disabled && panneau && !panneau.classList.contains('hidden')) champ.focus();
    }, 0);
  }

  function ouvrirPanneau(estOuvert) {
    if (!panneau || !boutonLauncher) return;
    const ouvert = typeof estOuvert === 'boolean' ? estOuvert : panneau.classList.contains('hidden');
    panneau.classList.toggle('hidden', !ouvert);
    boutonLauncher.setAttribute('aria-expanded', String(ouvert));
    boutonLauncher.setAttribute('aria-label', ouvert ? "Fermer l'assistant SmartCampus" : "Ouvrir l'assistant SmartCampus");

    if (ouvert) {
      if (!historiqueCharge && !chargementHistorique && conversationId) {
        restaurerHistorique().then(focusChamp);
      } else {
        focusChamp();
      }
    } else {
      boutonLauncher.focus();
    }
  }

  // ---------------------------------------------------------------- historique
  async function restaurerHistorique() {
    if (!utilisateur || !conversationId || chargementHistorique) return;
    const mon = generation;
    const id = conversationId;
    chargementHistorique = true;
    historiqueCharge = false;
    effacerErreur();
    majComposer();
    dessinerMessages();

    try {
      const data = await api('/api/conversations/' + encodeURIComponent(id));
      if (mon !== generation || !utilisateur) return;
      if (!data || !Array.isArray(data.messages)) {
        throw new SC.ApiError(502, 'Le service IA a renvoyé une réponse invalide.');
      }
      messages = data.messages
        .filter(m => m && (m.role === 'user' || m.role === 'assistant') && typeof m.content === 'string')
        .map(m => ({ role: m.role, content: m.content }));
      conversationId = typeof data.conversation_id === 'string' && data.conversation_id ? data.conversation_id : id;
      ecrireId(utilisateur.id, conversationId);
      avertissement = null;
      historiqueCharge = true;
    } catch (e) {
      if (mon !== generation || !utilisateur) return;
      if (e && e.status === 401) return;
      if (e && e.status === 404) {
        oublierConversation();
        messages = [];
        avertissement = "La conversation précédente n'est plus disponible. Envoyez un message pour en démarrer une nouvelle.";
        historiqueCharge = true;
        effacerErreur();
      } else {
        historiqueCharge = false;
        afficherErreur(classerErreur(e), () => restaurerHistorique().then(focusChamp));
      }
    } finally {
      if (mon === generation) {
        chargementHistorique = false;
        majComposer();
        dessinerMessages();
      }
    }
  }

  // ---------------------------------------------------------------- envoi
  async function envoyerMessage(texteForce) {
    if (!utilisateur || envoiEnCours || chargementHistorique) return;
    const texte = (typeof texteForce === 'string' ? texteForce : (champ ? champ.value : '')).trim();
    if (!texte) {
      if (champ) champ.focus();
      return;
    }
    if (texte.length > MAX_MESSAGE) {
      afficherErreur('Le message ne doit pas dépasser ' + MAX_MESSAGE + ' caractères.');
      if (champ) champ.focus();
      return;
    }

    const mon = generation;
    const idConversation = conversationId;
    effacerErreur();
    envoiEnCours = true;
    messageEnAttente = texte;
    if (champ) champ.value = '';
    majComposer();
    dessinerMessages();

    const corps = idConversation
      ? { message: texte, conversation_id: idConversation }
      : { message: texte };

    try {
      const data = await api('/api/chat', { method: 'POST', body: corps });
      if (mon !== generation || !utilisateur) return;
      if (!data || typeof data.reply !== 'string' || typeof data.conversation_id !== 'string' || !data.conversation_id) {
        throw new SC.ApiError(502, 'Le service IA a renvoyé une réponse invalide.');
      }
      messages.push({ role: 'user', content: texte });
      messages.push({ role: 'assistant', content: data.reply });
      conversationId = data.conversation_id;
      ecrireId(utilisateur.id, conversationId);
      avertissement = null;
      historiqueCharge = true;
      messageEnAttente = null;
      envoiEnCours = false;
      majComposer();
      dessinerMessages();
    } catch (e) {
      if (mon !== generation || !utilisateur) return;
      if (e && e.status === 401) return;
      const statut = e && typeof e.status === 'number' ? e.status : null;
      if (statut === 404) {
        oublierConversation();
        messages = [];
        historiqueCharge = true;
        avertissement = null;
      }
      messageEnAttente = null;
      envoiEnCours = false;
      if (champ && !champ.value.trim()) champ.value = texte;
      majComposer();
      dessinerMessages();
      afficherErreur(
        statut === 404
          ? "Cette conversation n'est plus disponible. Réessayez pour en démarrer une nouvelle."
          : classerErreur(e),
        statut !== 400 ? () => envoyerMessage(texte) : null);
      if (champ) champ.focus();
    } finally {
      if (mon === generation && (envoiEnCours || messageEnAttente || chargementHistorique)) {
        messageEnAttente = null;
        envoiEnCours = false;
        majComposer();
        dessinerMessages();
      }
    }
  }

  // ---------------------------------------------------------------- nouvelle conversation
  async function nouvelleConversation() {
    if (!utilisateur || envoiEnCours || chargementHistorique) return;
    const ancien = conversationId;
    generation++;
    conversationId = null;
    ecrireId(utilisateur.id, null);
    messages = [];
    messageEnAttente = null;
    avertissement = null;
    historiqueCharge = true;
    effacerErreur();
    if (champ) champ.value = '';
    majComposer();
    dessinerMessages();
    SC.toast('Nouvelle conversation prête.');
    if (champ) champ.focus();

    if (!ancien) return;
    try {
      await api('/api/conversations/' + encodeURIComponent(ancien), { method: 'DELETE' });
    } catch (e) {
      if (e && e.status === 401) return;
      /* L'ancienne conversation est déjà oubliée côté client ; une erreur réseau ne bloque pas la nouvelle. */
    }
  }

  // ---------------------------------------------------------------- montage / démontage
  function monter(user) {
    if (monte) return;
    monte = true;
    utilisateur = user;
    generation++;
    conversationId = lireId(user.id);
    messages = [];
    historiqueCharge = !conversationId;
    chargementHistorique = false;
    envoiEnCours = false;
    messageEnAttente = null;
    avertissement = null;

    boutonLauncher = el('button', {
      class: 'chat-launcher',
      type: 'button',
      'aria-label': "Ouvrir l'assistant SmartCampus",
      'aria-expanded': 'false',
      'aria-controls': 'chat-assistant-panel',
      onclick: () => ouvrirPanneau(),
    }, SC.svgIcon(ICON_CHAT), el('span', {}, 'Assistant'));

    boutonNouvelle = el('button', {
      class: 'chat-head-btn',
      type: 'button',
      'aria-label': 'Nouvelle conversation',
      title: 'Nouvelle conversation',
      onclick: () => nouvelleConversation(),
    }, SC.svgIcon(ICON_NEW));

    const boutonFermer = el('button', {
      class: 'chat-head-btn',
      type: 'button',
      'aria-label': "Fermer l'assistant",
      title: 'Fermer',
      onclick: () => ouvrirPanneau(false),
    }, SC.svgIcon(ICON_CLOSE));

    const entete = el('div', { class: 'chat-head' },
      el('div', { class: 'chat-head-icon' }, SC.svgIcon(ICON_CHAT)),
      el('div', { class: 'chat-head-text' },
        el('strong', { id: 'chat-assistant-titre' }, 'Assistant SmartCampus'),
        el('span', {}, 'Réponses générées par IA')),
      el('div', { class: 'chat-head-actions' }, boutonNouvelle, boutonFermer));

    zoneMessages = el('div', {
      class: 'chat-messages',
      role: 'log',
      'aria-live': 'polite',
      'aria-relevant': 'additions text',
      'aria-label': "Conversation avec l'assistant",
    });

    zoneErreur = el('div', { class: 'alert alert-error chat-error hidden', role: 'alert' });

    champ = el('textarea', {
      id: 'chat-input',
      class: 'chat-input',
      name: 'message',
      rows: '2',
      maxlength: String(MAX_MESSAGE),
      placeholder: 'Écrivez votre message…',
      autocomplete: 'off',
    });
    champ.addEventListener('keydown', e => {
      if (e.key === 'Enter' && !e.shiftKey && !e.isComposing && e.keyCode !== 229) {
        e.preventDefault();
        envoyerMessage();
      }
    });

    boutonEnvoyer = el('button', {
      class: 'btn btn-primary chat-send',
      type: 'submit',
      'aria-label': 'Envoyer le message',
      title: 'Envoyer le message',
    }, SC.svgIcon(ICON_SEND));

    const formulaire = el('form', {
      class: 'chat-form',
      onsubmit: e => { e.preventDefault(); envoyerMessage(); },
    },
      el('label', { class: 'sr-only', for: 'chat-input' }, 'Votre message'),
      champ,
      boutonEnvoyer);

    panneau = el('section', {
      id: 'chat-assistant-panel',
      class: 'chat-panel hidden',
      role: 'dialog',
      'aria-labelledby': 'chat-assistant-titre',
      'aria-busy': 'false',
    }, entete, zoneMessages, zoneErreur, formulaire);

    racine = el('div', { class: 'chat-assistant' }, panneau, boutonLauncher);
    document.body.append(racine);
    dessinerMessages();
    majComposer();
  }

  function deconnecter() {
    generation++;
    if (utilisateur) ecrireId(utilisateur.id, null);
    utilisateur = null;
    conversationId = null;
    messages = [];
    messageEnAttente = null;
    avertissement = null;
    envoiEnCours = false;
    chargementHistorique = false;
    if (racine) racine.remove();
    racine = null;
    panneau = null;
    boutonLauncher = null;
    boutonNouvelle = null;
    zoneMessages = null;
    zoneErreur = null;
    champ = null;
    boutonEnvoyer = null;
    monte = false;
  }

  document.addEventListener('sc:auth', e => {
    if (e && e.detail && e.detail.user) monter(e.detail.user);
  });
  document.addEventListener('sc:logout', deconnecter);
  document.addEventListener('keydown', e => {
    if (e.key === 'Escape' && panneau && !panneau.classList.contains('hidden')
      && !document.querySelector('dialog[open]')) {
      ouvrirPanneau(false);
    }
  });

  // Filet de sécurité si l'événement d'authentification a déjà été émis.
  if (typeof SC.sessionCourante === 'function') {
    const session = SC.sessionCourante();
    if (session && session.user) monter(session.user);
  }
})();
