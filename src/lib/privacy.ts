// Blocks secrets (passwords, OTPs, PINs, card numbers) from memory and history.

const SECRET_WORDS = [
  /\b(password|passcode|passwd|pwd)\b/i,
  /\b(otp|one[\s-]?time[\s-]?(password|code)|verification code|2fa|auth(entication)? code)\b/i,
  /\b(pin|upi pin|atm pin|cvv|cvc)\b/i,
  /पासवर्ड|ओटीपी|पिन/,
];
const CARD = /(?<!\d)(?:\d[ -]?){13,19}(?!\d)/;
const CODE = /(?<!\d)\d{4,8}(?!\d)/g;

export function isSensitive(text: string): boolean {
  return CARD.test(text) || SECRET_WORDS.some((r) => r.test(text));
}

export function redact(text: string): string {
  let out = text.replace(new RegExp(CARD.source, "g"), "[redacted]");
  if (SECRET_WORDS.some((r) => r.test(out))) out = out.replace(CODE, "[redacted]");
  return out;
}
