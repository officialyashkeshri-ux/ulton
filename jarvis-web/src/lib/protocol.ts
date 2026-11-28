import type { LanguageMode } from "./text";

/** Raw Gemini content part, round-tripped so function calls keep their thought signatures. */
export interface GeminiPart {
  text?: string;
  thought?: boolean;
  thoughtSignature?: string;
  functionCall?: { name: string; args?: Record<string, unknown> };
}

export interface InlineImage { mimeType: "image/jpeg" | "image/png" | "image/webp"; data: string }

export type ClientTurn =
  | { role: "user"; text: string; image?: InlineImage }
  | { role: "model"; parts: GeminiPart[] }
  | { role: "tool"; responses: { name: string; response: Record<string, unknown> }[] };

export interface ChatRequest {
  turns: ClientTurn[];
  model?: string;
  language: LanguageMode;
  page: string;
  memories: { key: string; value: string }[];
  localTime?: string;
}

/** Newline-delimited JSON events streamed from /api/chat to the browser. */
export type StreamEvent =
  | { type: "text"; text: string }
  | { type: "tool_call"; name: string; args: Record<string, unknown> }
  | { type: "done"; parts: GeminiPart[]; finishReason?: string; model: string }
  | { type: "error"; code: ErrorCode; message: string };

export type ErrorCode =
  | "not_configured" | "unauthorized" | "rate_limited" | "bad_request" | "auth" | "quota"
  | "model_not_found" | "server" | "network" | "safety" | "bad_response";

export interface VisionRequest { image: InlineImage; question: string; language: LanguageMode; model?: string }

export const LIMITS = {
  maxTurns: 60,
  maxTextChars: 8000,
  maxImageBase64: 6_000_000, // ~4.5 MB image
  maxMemories: 50,
  maxBodyBytes: 7_000_000,
};
