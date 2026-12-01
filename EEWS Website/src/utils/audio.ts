type AlertLevel = 'NORMAL' | 'ADVISORY' | 'WARNING' | 'CRITICAL';

let audioCtx: AudioContext | null = null;

function getAudioContext(): AudioContext | null {
  if (typeof window === 'undefined') return null;
  if (!audioCtx) {
    const Ctx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    if (Ctx) audioCtx = new Ctx();
  }
  if (audioCtx && audioCtx.state === 'suspended') {
    void audioCtx.resume();
  }
  return audioCtx;
}

/**
 * Plays a synthesized JQuake-inspired EEWS chime/siren using Web Audio API.
 */
export function playEewsAlertSound(level: AlertLevel): void {
  const ctx = getAudioContext();
  if (!ctx || level === 'NORMAL') return;

  const now = ctx.currentTime;

  if (level === 'ADVISORY') {
    playTone(ctx, 784, now, 0.14, 0.18, 'sine');
    playTone(ctx, 1046.5, now + 0.16, 0.22, 0.18, 'sine');
    return;
  }

  if (level === 'WARNING') {
    for (let i = 0; i < 3; i++) {
      const start = now + i * 0.32;
      playTone(ctx, 880, start, 0.13, 0.25, 'triangle');
      playTone(ctx, 660, start + 0.14, 0.13, 0.25, 'triangle');
    }
    return;
  }

  // CRITICAL: urgent dual-tone EEWS chime
  for (let i = 0; i < 4; i++) {
    const start = now + i * 0.28;
    playTone(ctx, 987.77, start, 0.12, 0.32, 'sawtooth');
    playTone(ctx, 1318.51, start + 0.12, 0.12, 0.32, 'sawtooth');
  }
}

function playTone(
  ctx: AudioContext,
  freq: number,
  startTime: number,
  duration: number,
  volume: number,
  type: OscillatorType
): void {
  const osc = ctx.createOscillator();
  const gain = ctx.createGain();
  osc.type = type;
  osc.frequency.setValueAtTime(freq, startTime);

  gain.gain.setValueAtTime(0.0001, startTime);
  gain.gain.exponentialRampToValueAtTime(volume, startTime + 0.015);
  gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);

  osc.connect(gain);
  gain.connect(ctx.destination);

  osc.start(startTime);
  osc.stop(startTime + duration + 0.02);
}
