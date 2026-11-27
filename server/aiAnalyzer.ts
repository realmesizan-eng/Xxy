import { GoogleGenAI, ThinkingLevel, Type } from '@google/genai';

export type AiAnalyzeMode = 'sms' | 'url' | 'app' | 'general';

export interface AiThreatAnalysis {
  verdict: 'SAFE' | 'CAUTION' | 'SUSPICIOUS' | 'HIGH_RISK';
  riskScore: number;
  summary: string;
  banglaSummary: string;
  indicators: string[];
  recommendedActions: string[];
  model: string;
}

const VALID_MODES = new Set<AiAnalyzeMode>(['sms', 'url', 'app', 'general']);

export async function analyzeThreatWithGemini(
  mode: AiAnalyzeMode,
  content: string,
  lang: 'bn' | 'en' = 'bn'
): Promise<AiThreatAnalysis> {
  if (!VALID_MODES.has(mode)) {
    throw new Error('Invalid AI analysis mode.');
  }

  const trimmed = content.trim();
  if (trimmed.length < 3 || trimmed.length > 2500) {
    throw new Error('Input for AI analysis must be between 3 and 2500 characters.');
  }

  const apiKey = process.env.GEMINI_API_KEY?.trim();
  if (!apiKey) {
    throw new Error(
      'GEMINI_API_KEY is not configured in Settings > Secrets. Add GEMINI_API_KEY on the server to enable live Gemini AI Threat Shield.'
    );
  }

  const ai = new GoogleGenAI({
    apiKey,
    httpOptions: {
      headers: {
        'User-Agent': 'aistudio-build',
      },
    },
  });

  const systemInstruction = [
    'You are ZENTRIX AI Threat Shield, a factual Android & Bangladesh mobile-banking cybersecurity analyst.',
    'Analyze the user-provided SMS text, URL, or installed Android app metadata (package name, installer, permissions).',
    'Focus especially on Bangladesh scam patterns (fake bKash/Nagad/DBBL alerts, OTP/PIN phishing, urgency scams, lookalike domains, sideloaded APK trojan permissions like READ_SMS + SYSTEM_ALERT_WINDOW + REQUEST_INSTALL_PACKAGES).',
    'CRITICAL RULES:',
    '1. Never claim 100% protection or fabricate malware signatures.',
    '2. Never request or tell the user to enter a banking PIN, OTP, or password.',
    '3. Keep ZENTRIX independent — never claim affiliation with bKash or Nagad.',
    '4. Always return valid JSON matching the exact schema.',
    lang === 'bn'
      ? '5. Write clear, helpful Bangla in banglaSummary and indicators/recommendedActions (or concise bilingual Bangla + English technical terms).'
      : '5. Write clear English in summary, indicators, and recommendedActions, plus a concise Bangla translation in banglaSummary.',
  ].join('\n');

  const prompt = `Analysis Type: ${mode.toUpperCase()}\nPreferred Language: ${lang === 'bn' ? 'Bangla' : 'English'}\n\nData to audit:\n"""\n${trimmed}\n"""`;

  const candidateModels: Array<{ name: string; useThinking: boolean }> = [
    { name: 'gemini-4-hydrogen', useThinking: true },
    { name: 'gemini-3.1-flash-lite', useThinking: false },
  ];

  let responseText = '';
  let usedModel = candidateModels[0].name;
  let lastError: unknown = null;

  for (const candidate of candidateModels) {
    try {
      const response = await ai.models.generateContent({
        model: candidate.name,
        contents: prompt,
        config: {
          systemInstruction,
          ...(candidate.useThinking ? { thinkingConfig: { thinkingLevel: ThinkingLevel.LOW } } : {}),
          responseMimeType: 'application/json',
          responseSchema: {
            type: Type.OBJECT,
            properties: {
              verdict: {
                type: Type.STRING,
                description: 'Must be one of: SAFE, CAUTION, SUSPICIOUS, HIGH_RISK',
              },
              riskScore: {
                type: Type.INTEGER,
                description: 'Numeric risk score from 0 (lowest risk) to 100 (highest risk)',
              },
              summary: {
                type: Type.STRING,
                description: 'Concise factual English risk assessment summary.',
              },
              banglaSummary: {
                type: Type.STRING,
                description: 'Concise factual Bangla risk assessment summary.',
              },
              indicators: {
                type: Type.ARRAY,
                items: { type: Type.STRING },
                description: 'Concrete risk or safety indicators observed in the input.',
              },
              recommendedActions: {
                type: Type.ARRAY,
                items: { type: Type.STRING },
                description: 'Actionable, policy-compliant safety steps for the user.',
              },
            },
            required: ['verdict', 'riskScore', 'summary', 'banglaSummary', 'indicators', 'recommendedActions'],
          },
        },
      });
      responseText = (response.text ?? '').trim();
      usedModel = candidate.name;
      if (responseText) {
        break;
      }
    } catch (err) {
      lastError = err;
      const errMsg = err instanceof Error ? err.message : String(err);
      const isTransientDemand =
        errMsg.includes('503') ||
        errMsg.includes('UNAVAILABLE') ||
        errMsg.includes('high demand') ||
        errMsg.includes('429');
      if (!isTransientDemand) {
        throw err;
      }
    }
  }

  const rawText = responseText;
  if (!rawText) {
    if (lastError instanceof Error) {
      throw lastError;
    }
    throw new Error('Gemini AI returned an empty response.');
  }

  let parsed: Partial<AiThreatAnalysis>;
  try {
    parsed = JSON.parse(rawText) as Partial<AiThreatAnalysis>;
  } catch {
    throw new Error('Failed to parse structured JSON from Gemini AI.');
  }

  const allowedVerdicts = new Set(['SAFE', 'CAUTION', 'SUSPICIOUS', 'HIGH_RISK']);
  const verdict = allowedVerdicts.has(String(parsed.verdict))
    ? (parsed.verdict as AiThreatAnalysis['verdict'])
    : 'CAUTION';

  const scoreNum = typeof parsed.riskScore === 'number' && Number.isFinite(parsed.riskScore)
    ? Math.min(100, Math.max(0, Math.round(parsed.riskScore)))
    : 50;

  return {
    verdict,
    riskScore: scoreNum,
    summary: typeof parsed.summary === 'string' && parsed.summary.trim() ? parsed.summary.trim() : 'AI analysis completed.',
    banglaSummary:
      typeof parsed.banglaSummary === 'string' && parsed.banglaSummary.trim()
        ? parsed.banglaSummary.trim()
        : 'AI নিরাপত্তা বিশ্লেষণ সম্পন্ন হয়েছে।',
    indicators: Array.isArray(parsed.indicators)
      ? parsed.indicators.filter((x): x is string => typeof x === 'string' && x.trim().length > 0).slice(0, 8)
      : [],
    recommendedActions: Array.isArray(parsed.recommendedActions)
      ? parsed.recommendedActions.filter((x): x is string => typeof x === 'string' && x.trim().length > 0).slice(0, 6)
      : [],
    model: usedModel,
  };
}
