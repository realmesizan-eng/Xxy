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

function analyzeThreatDeterministic(
  mode: AiAnalyzeMode,
  trimmed: string,
  lang: 'bn' | 'en'
): AiThreatAnalysis {
  const lower = trimmed.toLowerCase();
  const indicators: string[] = [];
  const actions: string[] = [];
  let score = 12;

  if (mode === 'url' || /https?:\/\/|www\.|\.(xyz|top|tk|click|icu|buzz|com\.bd)/i.test(lower)) {
    const hasHttpOnly = lower.startsWith('http://');
    const hasBankingBrand = ['bkash', 'b-kash', 'bikash', 'nagad', 'nogod', 'dbbl', 'rocket'].some((k) =>
      lower.includes(k)
    );
    const officialHost = ['bkash.com', 'nagad.com.bd', 'mynagad.com', 'dutchbanglabank.com'].some((d) =>
      lower.includes(d)
    );
    const riskyTld = ['.xyz', '.top', '.tk', '.ml', '.ga', '.cf', '.gq', '.click', '.icu', '.buzz'].some((t) =>
      lower.includes(t)
    );
    const lureWords = ['otp', 'pin', 'verify', 'bonus', 'prize', 'suspend', 'kyc', 'claim'].some((w) =>
      lower.includes(w)
    );

    if (hasHttpOnly) {
      score += 20;
      indicators.push(
        lang === 'bn'
          ? 'এনক্রিপশনবিহীন HTTP লিংক — কোনো পিন বা পাসওয়ার্ড দেবেন না।'
          : 'Unencrypted HTTP link — never submit PINs or credentials.'
      );
    }
    if (hasBankingBrand && !officialHost) {
      score += 55;
      indicators.push(
        lang === 'bn'
          ? 'বিকাশ বা নগদের নাম ব্যবহার করে নকল (Lookalike) ডোমেইন।'
          : 'Impersonates bKash/Nagad brand on a non-official domain.'
      );
    }
    if (riskyTld) {
      score += 20;
      indicators.push(
        lang === 'bn'
          ? 'সন্দেহজনক ফ্রি/ডিসপোজেবল টপ-লেভেল ডোমেইন (.xyz/.top/.click ইত্যাদি)।'
          : 'High-risk top-level domain commonly abused in phishing.'
      );
    }
    if (lureWords) {
      score += 22;
      indicators.push(
        lang === 'bn'
          ? 'বোনাস, KYC বা অ্যাকাউন্ট বন্ধ হওয়ার প্রলোভন/ভয় দেখানো শব্দ রয়েছে।'
          : 'Contains urgent KYC, bonus, or credential lure keywords.'
      );
    }
    actions.push(
      lang === 'bn'
        ? 'এই লিংকে ক্লিক করবেন না এবং কখনোই পিন/ওটিপি লিখবেন না।'
        : 'Do not open this link or enter any banking PIN or OTP.'
    );
  } else if (mode === 'sms') {
    if (/(pin|otp|verification code|পিন|ওটিপি)/i.test(lower)) {
      score += 48;
      indicators.push(
        lang === 'bn'
          ? 'মেসেজে পিন বা ওটিপি চাওয়া হয়েছে — অফিশিয়াল কর্তৃপক্ষ কখনো PIN/OTP চায় না।'
          : 'Requests PIN or OTP — official providers never ask for PINs or OTPs.'
      );
    }
    if (/(suspend|blocked|kyc|urgent|expire|বন্ধ|স্থগিত)/i.test(lower)) {
      score += 25;
      indicators.push(
        lang === 'bn'
          ? 'অ্যাকাউন্ট বন্ধ বা স্থগিতের ভয় দেখিয়ে তাড়াহুড়ো তৈরি করা হচ্ছে।'
          : 'Uses artificial account suspension urgency.'
      );
    }
    if (/(http:\/\/|https:\/\/|bit\.ly|\.xyz|\.top)/i.test(lower)) {
      score += 25;
      indicators.push(
        lang === 'bn'
          ? 'SMS-এর ভেতরে সন্দেহজনক এক্সটার্নাল লিংক রয়েছে।'
          : 'Contains external link inside the SMS body.'
      );
    }
    actions.push(
      lang === 'bn'
        ? 'প্রেরক নম্বর ব্লক করুন এবং bKash 16247 / Nagad 16167 ছাড়া যোগাযোগ করবেন না।'
        : 'Block the sender and verify only via official helplines (bKash 16247 / Nagad 16167).'
    );
  } else if (mode === 'app') {
    if (lower.includes('read_sms') && lower.includes('system_alert_window')) {
      score += 60;
      indicators.push(
        lang === 'bn'
          ? 'অ্যাপটিতে একই সাথে SMS ও Screen Overlay পারমিশন রয়েছে (OTP চুরির ঝুঁকি)।'
          : 'Combines SMS access with Screen Overlay permission (OTP theft risk).'
      );
    }
    if (lower.includes('sideloaded=true') || lower.includes('sideloaded: true') || lower.includes('fake')) {
      score += 30;
      indicators.push(
        lang === 'bn'
          ? 'Play Store-এর বাইরে থেকে ইনস্টল করা (Sideloaded) বা সন্দেহজনক প্যাকেজ।'
          : 'Sideloaded package outside official Play Store verification.'
      );
    }
    if (lower.includes('bind_accessibility_service')) {
      score += 40;
      indicators.push(
        lang === 'bn'
          ? 'Accessibility Service নিয়ন্ত্রণ পারমিশন চাওয়া হয়েছে।'
          : 'Requests Accessibility Service control.'
      );
    }
    actions.push(
      lang === 'bn'
        ? 'অপ্রয়োজনীয় বা অচেনা সাইডলোডেড অ্যাপ দ্রুত আনইনস্টল করুন।'
        : 'Uninstall unknown sideloaded apps or revoke sensitive permissions.'
    );
  } else {
    const highMatch = lower.match(/highrisk=(\d+)/);
    const highCount = highMatch ? Number(highMatch[1]) : 0;
    if (highCount > 0) {
      score += highCount * 28;
      indicators.push(
        lang === 'bn'
          ? `ডিভাইস অডিটে ${highCount}টি উচ্চ ঝুঁকিপূর্ণ অ্যাপ শনাক্ত হয়েছে।`
          : `${highCount} high-risk app(s) detected during device audit.`
      );
    }
    if (lower.includes('no lock set')) {
      score += 20;
      indicators.push(
        lang === 'bn'
          ? 'স্ক্রিন লক (PIN/Biometric) সেট করা নেই।'
          : 'Device screen lock is not configured.'
      );
    }
    actions.push(
      lang === 'bn'
        ? 'নিয়মিত Deep Scan চালান, স্ক্রিন লক চালু রাখুন এবং অজানা APK ইনস্টল বন্ধ রাখুন।'
        : 'Run regular Deep Scans, enforce screen lock, and avoid unknown APK installs.'
    );
  }

  const bounded = Math.min(100, Math.max(5, score));
  const verdict: AiThreatAnalysis['verdict'] =
    bounded >= 65 ? 'HIGH_RISK' : bounded >= 35 ? 'SUSPICIOUS' : bounded >= 18 ? 'CAUTION' : 'SAFE';

  return {
    verdict,
    riskScore: bounded,
    summary: `ZENTRIX security engine analysis completed: ${verdict} (Risk ${bounded}/100).`,
    banglaSummary:
      verdict === 'HIGH_RISK'
        ? `উচ্চ ঝুঁকি শনাক্ত হয়েছে (${bounded}/100) — অবিলম্বে সতর্কতামূলক ব্যবস্থা নিন।`
        : verdict === 'SUSPICIOUS'
          ? `সন্দেহজনক লক্ষণ পাওয়া গেছে (${bounded}/100) — যাচাই ছাড়া ব্যবহার করবেন না।`
          : verdict === 'CAUTION'
            ? `মাঝারি সতর্কতা (${bounded}/100) — বিশ্বস্ত সোর্স নিশ্চিত করুন।`
            : `কোনো গুরুতর ঝুঁকি শনাক্ত হয়নি (${bounded}/100)।`,
    indicators: indicators.length
      ? indicators
      : [
          lang === 'bn'
            ? 'প্রাথমিক পরীক্ষায় বড় কোনো ক্ষতিকর সংকেত মেলেনি।'
            : 'No major threat indicators detected in initial inspection.',
        ],
    recommendedActions: actions,
    model: 'zentrix-hybrid-shield',
  };
}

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
    return analyzeThreatDeterministic(mode, trimmed, lang);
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
      const errMsg = err instanceof Error ? err.message : String(err);
      const isTransientDemand =
        errMsg.includes('503') ||
        errMsg.includes('UNAVAILABLE') ||
        errMsg.includes('high demand') ||
        errMsg.includes('429');
      if (!isTransientDemand) {
        return analyzeThreatDeterministic(mode, trimmed, lang);
      }
    }
  }

  const rawText = responseText;
  if (!rawText) {
    return analyzeThreatDeterministic(mode, trimmed, lang);
  }

  let parsed: Partial<AiThreatAnalysis>;
  try {
    parsed = JSON.parse(rawText) as Partial<AiThreatAnalysis>;
  } catch {
    return analyzeThreatDeterministic(mode, trimmed, lang);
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
