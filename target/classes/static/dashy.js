// IIFE to encapsulate Dashy chat functionality
(function () {
  // DOM element references for chat interface
  const messagesEl = document.getElementById('dashyChatMessages');
  const form = document.getElementById('dashyChatForm');
  const input = document.getElementById('dashyChatInput');
  const sendBtn = document.getElementById('dashyChatSend');
  const statusEl = document.getElementById('dashyChatStatus');
  const avatarEl = document.getElementById('dashyChatAvatar');

  // Exit if required elements are missing
  if (!messagesEl || !form || !input || !sendBtn) {
    return;
  }

  // Conversation history array
  const history = [];
  // Copy mascot SVG to avatar
  const mascotSvg = document.querySelector('.dashy-svg');
  if (avatarEl && mascotSvg) {
    avatarEl.innerHTML = mascotSvg.outerHTML;
  }

  // Add welcome message from Dashy
  addMessage('dashy', "Hi! I'm Dashy, your DASHSENSE mascot. Ask me about safe driving or how to get better results—I can't change the site or Gemini reports.");

  // Handle chat form submission
  form.addEventListener('submit', async (event) => {
    event.preventDefault();
    const message = input.value.trim();
    if (!message || sendBtn.disabled) {
      return;
    }

    input.value = '';
    addMessage('user', message);
    setBusy(true);

    const controller = new AbortController();
    const timeoutId = window.setTimeout(() => controller.abort(), 100000);
    try {
      const response = await fetch('/api/dashy/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        signal: controller.signal,
        body: JSON.stringify({
          message,
          history: history.slice(-10)
        })
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) {
        throw new Error(data.error || data.message || 'Dashy is unavailable right now.');
      }
      const reply = typeof data.reply === 'string' && data.reply.trim()
        ? data.reply.trim()
        : 'Hmm, I did not catch that.';
      addMessage('dashy', reply);
      history.push({ role: 'user', content: message });
      history.push({ role: 'dashy', content: reply });
    } catch (error) {
      addMessage('dashy', error.name === 'AbortError'
        ? 'Dashy took too long to respond. Please try again.'
        : error.message || 'Dashy is unavailable right now.', true);
    } finally {
      window.clearTimeout(timeoutId);
      setBusy(false);
      input.focus();
    }
  });

  // Add a message to the chat interface
  function addMessage(role, text, isError = false) {
    const messageEl = document.createElement('div');
    messageEl.className = `dashy-msg dashy-msg-${role}${isError ? ' dashy-msg-error' : ''}`;

    const bubble = document.createElement('div');
    bubble.className = 'dashy-bubble';
    bubble.textContent = text;

    messageEl.appendChild(bubble);
    messagesEl.appendChild(messageEl);
    messageEl.scrollIntoView({ block: 'nearest' });
  }

  // Set busy state and show typing indicator
  function setBusy(busy) {
    sendBtn.disabled = busy;
    input.disabled = busy;
    if (statusEl) {
      statusEl.textContent = busy ? 'Dashy is typing…' : 'Mascot · online';
    }
    const existingTyping = messagesEl.querySelector('[data-typing="true"]');
    if (existingTyping) {
      existingTyping.remove();
    }
    if (busy) {
      const typing = document.createElement('div');
      typing.className = 'dashy-msg dashy-msg-dashy dashy-typing';
      typing.dataset.typing = 'true';
      typing.innerHTML = '<span></span><span></span><span></span>';
      messagesEl.appendChild(typing);
      typing.scrollIntoView({ block: 'nearest' });
    }
  }
})();
