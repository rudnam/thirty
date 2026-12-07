// Gentle audio chime and optional browser notification when thirty minutes are up.

/**
 * Plays a warm, two-partial harmonic chime via Web Audio API.
 * Fails silently if audio is blocked or unsupported (e.g., headless browsers).
 */
export function playTimeUpChime() {
  try {
    const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!AudioCtx) return;
    const ctx = new AudioCtx();
    const now = ctx.currentTime;
    const master = ctx.createGain();
    master.gain.setValueAtTime(0.0001, now);
    master.gain.exponentialRampToValueAtTime(0.12, now + 0.04);
    master.gain.exponentialRampToValueAtTime(0.0001, now + 1.4);
    master.connect(ctx.destination);

    for (const [freq, weight] of [
      [528, 1],
      [792, 0.35],
    ] as const) {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(freq, now);
      gain.gain.setValueAtTime(weight, now);
      osc.connect(gain);
      gain.connect(master);
      osc.start(now);
      osc.stop(now + 1.45);
    }

    setTimeout(() => void ctx.close().catch(() => {}), 1600);
  } catch {
    // Audio blocked or unavailable; ignore.
  }
}

/** Shows a quiet desktop notification if the tab is hidden and permission was already granted. */
export function notifyTimeUp(target: string, body: string) {
  try {
    if (!document.hidden || !('Notification' in window) || Notification.permission !== 'granted') return;
    new Notification(target, { body, silent: true });
  } catch {
    // Notifications unavailable; ignore.
  }
}
