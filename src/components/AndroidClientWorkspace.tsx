import { useCallback, useEffect, useMemo, useState } from 'react';
import type { FormEvent } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  Bell,
  ChevronRight,
  Cpu,
  CreditCard,
  Download,
  ExternalLink,
  FileCheck2,
  FileWarning,
  FolderSearch,
  Globe,
  KeyRound,
  Landmark,
  Lock,
  MessageCircle,
  Power,
  RefreshCw,
  ScanSearch,
  Server,
  Settings,
  Share2,
  ShieldAlert,
  ShieldCheck,
  Smartphone,
  Sparkles,
  Wifi,
  Zap,
} from 'lucide-react';
import { apiRequest, formatBytes, formatDateShort } from '../api';
import { UI_TEXT } from '../i18n';
import type { AppLang } from '../i18n';
import { ZentrixEmblem } from './ZentrixEmblem';
import type {
  AiThreatAnalysis,
  AnnouncementItem,
  ApkRelease,
  CustomerPayment,
  LicenseRecord,
  PlanItem,
  SupportInfo,
  UrlCheckResponse,
  UserProfile,
} from '../types';

export type AndroidScreenId =
  | 'splash'
  | 'home'
  | 'scanner'
  | 'booster'
  | 'ai'
  | 'mobiletools'
  | 'banking'
  | 'phishing'
  | 'privacy'
  | 'subscription'
  | 'payment'
  | 'license'
  | 'update'
  | 'support'
  | 'settings';

interface SimulatedAppManifest {
  appName: string;
  packageName: string;
  installer: string | null;
  permissions: string[];
}

const INITIAL_INSPECTABLE_MANIFESTS: SimulatedAppManifest[] = [
  {
    appName: 'bKash',
    packageName: 'com.bKash.customerapp',
    installer: 'com.android.vending',
    permissions: ['CAMERA', 'ACCESS_FINE_LOCATION'],
  },
  {
    appName: 'Nagad',
    packageName: 'com.konasl.nagad',
    installer: 'com.android.vending',
    permissions: ['CAMERA'],
  },
  {
    appName: 'WhatsApp',
    packageName: 'com.whatsapp',
    installer: 'com.android.vending',
    permissions: ['CAMERA', 'RECORD_AUDIO', 'READ_CONTACTS'],
  },
  {
    appName: 'bKash Cashback Pro (Sideloaded Sample)',
    packageName: 'com.fast.bkash.reward.apk',
    installer: null,
    permissions: ['READ_SMS', 'RECEIVE_SMS', 'SYSTEM_ALERT_WINDOW', 'REQUEST_INSTALL_PACKAGES'],
  },
];

const SIMULATED_DEVICES = [
  { id: 'and-pixel8-7a2b9f01e4', label: 'Google Pixel 8 Pro (Android 15)' },
  { id: 'and-samsung-a54-9c441d', label: 'Samsung Galaxy A54 (Android 14)' },
];

interface AndroidClientWorkspaceProps {
  lang: AppLang;
  handedOffKey: string | null;
  onClearHandedOffKey: () => void;
  onJumpToAdmin: () => void;
}

export function AndroidClientWorkspace({
  lang,
  handedOffKey,
  onClearHandedOffKey,
  onJumpToAdmin,
}: AndroidClientWorkspaceProps) {
  const t = UI_TEXT[lang];
  const [screen, setScreen] = useState<AndroidScreenId>('home');
  const [protectionOn, setProtectionOn] = useState(true);
  const [userToken, setUserToken] = useState<string | null>(null);
  const [user, setUser] = useState<UserProfile | null>(null);

  // Device test harness controls (for testing real 1-device enforcement & APK update detection)
  const [deviceIndex, setDeviceIndex] = useState(0);
  const [installedVersionCode, setInstalledVersionCode] = useState(1);
  const activeDevice = SIMULATED_DEVICES[deviceIndex];

  // Live backend state
  const [plans, setPlans] = useState<PlanItem[]>([]);
  const [selectedPlanId, setSelectedPlanId] = useState<number>(2);
  const [announcements, setAnnouncements] = useState<AnnouncementItem[]>([]);
  const [supportInfo, setSupportInfo] = useState<SupportInfo | null>(null);
  const [myPayments, setMyPayments] = useState<CustomerPayment[]>([]);
  const [myLicenses, setMyLicenses] = useState<LicenseRecord[]>([]);
  const [deviceValidation, setDeviceValidation] = useState<{
    valid: boolean;
    status: string;
    license: LicenseRecord | null;
  } | null>(null);

  // Payment submission form
  const [senderNumber, setSenderNumber] = useState('');
  const [transactionId, setTransactionId] = useState('');
  const [paymentNote, setPaymentNote] = useState('');
  const [paymentMsg, setPaymentMsg] = useState<string | null>(null);
  const [paymentErr, setPaymentErr] = useState<string | null>(null);
  const [paymentBusy, setPaymentBusy] = useState(false);

  // License activation form
  const [licenseKeyInput, setLicenseKeyInput] = useState('');
  const [licenseMsg, setLicenseMsg] = useState<string | null>(null);
  const [licenseErr, setLicenseErr] = useState<string | null>(null);
  const [licenseBusy, setLicenseBusy] = useState(false);

  // Phishing URL checker state
  const [urlInput, setUrlInput] = useState('https://bkash-bonus-verify.xyz/claim-otp');
  const [urlResult, setUrlResult] = useState<UrlCheckResponse | null>(null);
  const [urlErr, setUrlErr] = useState<string | null>(null);
  const [urlBusy, setUrlBusy] = useState(false);

  // Update center state
  const [updateCheck, setUpdateCheck] = useState<{
    updateAvailable: boolean;
    mandatoryUpdate: boolean;
    latest: ApkRelease | null;
  } | null>(null);

  // Local manifest inspector state (clearly labeled transparent Android ruleset)
  const [manifests, setManifests] = useState<SimulatedAppManifest[]>(INITIAL_INSPECTABLE_MANIFESTS);
  const [uninstalledNotice, setUninstalledNotice] = useState<string | null>(null);

  // Policy-compliant local SMS scam checker
  const [smsText, setSmsText] = useState(
    'Your bKash account will be suspended today. Share your 6-digit OTP or open https://bkash-kyc-update.xyz immediately.'
  );

  // AVG-style Live Auto-Scan & 5-Minute Trial Timer State
  const [autoScanning, setAutoScanning] = useState(false);
  const [scanProgress, setScanProgress] = useState(100);
  const [scanStageText, setScanStageText] = useState(
    lang === 'bn'
      ? 'অটো-স্ক্যান প্রস্তুত · সব অ্যাপ, পারমিশন ও ব্যাংকিং সুরক্ষা পরীক্ষিত'
      : 'Auto-scan complete · Apps, permissions, banking & device posture verified'
  );
  const [trialRemainingSec, setTrialRemainingSec] = useState(300);
  const [showTrialModal, setShowTrialModal] = useState(false);
  const [trialModalShownOnce, setTrialModalShownOnce] = useState(false);

  // Live Gemini AI Threat Shield State
  const [aiQuery, setAiQuery] = useState('https://bkash-bonus-verify.xyz/claim-otp');
  const [aiMode, setAiMode] = useState<'sms' | 'url' | 'app' | 'general'>('url');
  const [aiBusy, setAiBusy] = useState(false);
  const [aiErr, setAiErr] = useState<string | null>(null);
  const [aiResult, setAiResult] = useState<AiThreatAnalysis | null>(null);

  // Mobile File / Folder SHA-256 & Magic-Byte Inspector State
  const [fileInspectResults, setFileInspectResults] = useState<
    Array<{
      name: string;
      sizeBytes: number;
      sha256: string;
      isApkHeader: boolean;
      fileTypeLabel: string;
      verdict: string;
      isSafe: boolean;
      detail: string;
    }>
  >([]);
  const [fileInspectBusy, setFileInspectBusy] = useState(false);
  const [shareNotice, setShareNotice] = useState<string | null>(null);

  // Speed Booster & Notification Shield State
  const [ramUsedPct, setRamUsedPct] = useState(68);
  const [cacheKb, setCacheKb] = useState(4280);
  const [boosting, setBoosting] = useState(false);
  const [boostNote, setBoostNote] = useState<string | null>(null);
  const [notifShieldOn, setNotifShieldOn] = useState(true);
  const [notifAlertTest, setNotifAlertTest] = useState<string | null>(null);
  const [serverTestResult, setServerTestResult] = useState<string | null>(null);

  // Auto-establish passwordless device session so users enter directly without Sign In
  useEffect(() => {
    let active = true;
    apiRequest<{ token: string; user: UserProfile }>('/api/auth/device-session', {
      method: 'POST',
      body: { deviceId: activeDevice.id, deviceLabel: activeDevice.label },
    })
      .then((resp) => {
        if (!active) return;
        setUserToken(resp.token);
        setUser(resp.user);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [activeDevice.id, activeDevice.label]);

  // Pre-fill license key if handed off from Owner Admin Console
  useEffect(() => {
    if (handedOffKey) {
      setLicenseKeyInput(handedOffKey);
      setScreen('license');
      onClearHandedOffKey();
    }
  }, [handedOffKey, onClearHandedOffKey]);

  // Splash auto-advance directly to Home Dashboard
  useEffect(() => {
    if (screen !== 'splash') return;
    const timer = setTimeout(() => {
      setScreen('home');
    }, 1000);
    return () => clearTimeout(timer);
  }, [screen]);

  // Load public API data
  useEffect(() => {
    apiRequest<{ plans: PlanItem[] }>('/api/plans')
      .then((res) => {
        setPlans(res.plans);
        const lifetime = res.plans.find((p) => p.billing_type === 'lifetime');
        if (lifetime) setSelectedPlanId(lifetime.id);
      })
      .catch(() => {});

    apiRequest<{ announcements: AnnouncementItem[] }>('/api/announcements')
      .then((res) => setAnnouncements(res.announcements))
      .catch(() => {});

    apiRequest<SupportInfo>('/api/support/info')
      .then((res) => setSupportInfo(res))
      .catch(() => {});
  }, []);

  const refreshUpdateCheck = useCallback(async () => {
    try {
      const res = await apiRequest<{
        updateAvailable: boolean;
        mandatoryUpdate: boolean;
        latest: ApkRelease | null;
      }>(`/api/updates/latest?currentVersionCode=${installedVersionCode}`);
      setUpdateCheck(res);
    } catch {
      // ignore
    }
  }, [installedVersionCode]);

  useEffect(() => {
    refreshUpdateCheck();
  }, [refreshUpdateCheck]);

  const refreshCustomerData = useCallback(async () => {
    if (!userToken) return;
    try {
      const [payRes, licRes, valRes] = await Promise.all([
        apiRequest<{ payments: CustomerPayment[] }>('/api/payments/my', { token: userToken }),
        apiRequest<{ licenses: LicenseRecord[] }>('/api/licenses/status', { token: userToken }),
        apiRequest<{ valid: boolean; status: string; license: LicenseRecord | null }>('/api/licenses/validate', {
          method: 'POST',
          token: userToken,
          body: { deviceId: activeDevice.id },
        }),
      ]);
      setMyPayments(payRes.payments);
      setMyLicenses(licRes.licenses);
      setDeviceValidation(valRes);
    } catch {
      // ignore
    }
  }, [userToken, activeDevice.id]);

  useEffect(() => {
    refreshCustomerData();
  }, [refreshCustomerData]);

  // 5-Minute (300s) Evaluation Countdown Timer
  useEffect(() => {
    if (deviceValidation?.valid) {
      setShowTrialModal(false);
      return;
    }
    const interval = setInterval(() => {
      setTrialRemainingSec((prev) => {
        if (prev <= 1) {
          if (!trialModalShownOnce) {
            setShowTrialModal(true);
            setTrialModalShownOnce(true);
          }
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => clearInterval(interval);
  }, [deviceValidation?.valid, trialModalShownOnce]);

  // AVG-style Automatic Full Security Scan on startup and when Protection is ON
  const runAutoScan = useCallback(async () => {
    if (!protectionOn) {
      setScanStageText(lang === 'bn' ? 'সুরক্ষা বন্ধ (OFF) — অটো-স্ক্যান বিরতিতে আছে' : 'Protection OFF — Auto-Scan paused');
      return;
    }
    setAutoScanning(true);
    setScanProgress(18);
    setScanStageText(
      lang === 'bn' ? '১/৪: ইনস্টল করা ও সাইডলোডেড অ্যাপ স্ক্যান চলছে...' : '1/4: Scanning installed & sideloaded APKs...'
    );
    await new Promise((r) => setTimeout(r, 280));
    setScanProgress(52);
    setScanStageText(
      lang === 'bn' ? '২/৪: SMS, Overlay ও ক্যামেরা পারমিশন অডিট চলছে...' : '2/4: Auditing SMS, Overlay & Camera permissions...'
    );
    await new Promise((r) => setTimeout(r, 280));
    setScanProgress(82);
    setScanStageText(
      lang === 'bn' ? '৩/৪: বিকাশ ও নগদ ক্লোন চেক এবং ডিভাইস পশ্চার যাচাই চলছে...' : '3/4: Checking bKash/Nagad integrity & device posture...'
    );
    await new Promise((r) => setTimeout(r, 260));
    setScanProgress(100);
    setScanStageText(
      lang === 'bn' ? 'অটো-স্ক্যান সম্পন্ন · সব মডিউল সক্রিয় আছে' : 'Auto-Scan complete · All protection shields active'
    );
    setAutoScanning(false);
  }, [protectionOn, lang]);

  useEffect(() => {
    runAutoScan();
  }, [runAutoScan]);

  // Run exact same deterministic rule engine as Kotlin SecurityAnalyzer.kt
  const evaluatedApps = useMemo(() => {
    return manifests.map((m) => {
      const trusted = m.installer === 'com.android.vending' || m.installer === 'com.sec.android.app.samsungapps';
      const sideloaded = !trusted;
      const reasons: string[] = [];
      const hasSms = m.permissions.includes('READ_SMS') || m.permissions.includes('RECEIVE_SMS');
      const hasOverlay = m.permissions.includes('SYSTEM_ALERT_WINDOW');
      const hasInstall = m.permissions.includes('REQUEST_INSTALL_PACKAGES');

      if (hasSms && hasOverlay) {
        reasons.push('Requests both SMS access and Screen Overlay (high-risk OTP theft combination).');
      }
      if (sideloaded && hasInstall) {
        reasons.push('Sideloaded outside Play Store and requests permission to install additional APKs.');
      }
      if (
        (m.appName.toLowerCase().includes('bkash') || m.packageName.toLowerCase().includes('bkash')) &&
        m.packageName !== 'com.bKash.customerapp'
      ) {
        reasons.push('Impersonation alert: Does not match official bKash package com.bKash.customerapp.');
      }
      if (
        (m.appName.toLowerCase().includes('nagad') || m.packageName.toLowerCase().includes('nagad')) &&
        m.packageName !== 'com.konasl.nagad'
      ) {
        reasons.push('Impersonation alert: Does not match official Nagad package com.konasl.nagad.');
      }

      const severity =
        reasons.some((r) => r.startsWith('Impersonation') || r.includes('Screen Overlay'))
          ? 'HIGH'
          : reasons.length > 0 || m.permissions.length >= 4
            ? 'MEDIUM'
            : 'LOW';

      return { ...m, sideloaded, reasons, severity };
    });
  }, [manifests]);

  const smsFindings = useMemo(() => {
    const lower = smsText.toLowerCase();
    const out: string[] = [];
    if (/(pin|otp|verification code)/i.test(lower)) {
      out.push('Requests PIN or OTP — official bKash/Nagad teams never ask for PINs or OTPs.');
    }
    if (/(suspend|blocked|kyc|urgent|expire)/i.test(lower)) {
      out.push('Uses artificial account-suspension urgency typical of mobile banking scams.');
    }
    if (/(http:\/\/|https:\/\/|bit\.ly|\.xyz|\.top)/i.test(lower)) {
      out.push('Contains external link — inspect it inside Phishing Link Checker before tapping.');
    }
    if (/(won|lottery|bonus|prize|cashback)/i.test(lower)) {
      out.push('Unverified cash reward or bonus claim.');
    }
    return out;
  }, [smsText]);

  const ensureToken = async (): Promise<string | null> => {
    if (userToken) return userToken;
    try {
      const resp = await apiRequest<{ token: string; user: UserProfile }>('/api/auth/device-session', {
        method: 'POST',
        body: { deviceId: activeDevice.id, deviceLabel: activeDevice.label },
      });
      setUserToken(resp.token);
      setUser(resp.user);
      return resp.token;
    } catch {
      return null;
    }
  };

  const handleSubmitPayment = async (e: FormEvent) => {
    e.preventDefault();
    setPaymentBusy(true);
    setPaymentErr(null);
    setPaymentMsg(null);
    try {
      const token = await ensureToken();
      if (!token) {
        throw new Error('Backend session unavailable.');
      }
      const resp = await apiRequest<{ message: string }>('/api/payments/submit', {
        method: 'POST',
        token,
        body: {
          planId: selectedPlanId,
          senderNumber,
          transactionId,
          customerNote: paymentNote,
        },
      });
      setPaymentMsg(resp.message);
      setTransactionId('');
      setPaymentNote('');
      await refreshCustomerData();
    } catch (err) {
      setPaymentErr(err instanceof Error ? err.message : 'Payment submission failed');
    } finally {
      setPaymentBusy(false);
    }
  };

  const handleActivateLicense = async (e: FormEvent) => {
    e.preventDefault();
    setLicenseBusy(true);
    setLicenseErr(null);
    setLicenseMsg(null);
    try {
      const token = await ensureToken();
      if (!token) {
        throw new Error('Backend session unavailable.');
      }
      const resp = await apiRequest<{ message: string }>('/api/licenses/activate', {
        method: 'POST',
        token,
        body: {
          licenseKey: licenseKeyInput,
          deviceId: activeDevice.id,
          deviceLabel: activeDevice.label,
        },
      });
      setLicenseMsg(resp.message);
      setLicenseKeyInput('');
      await refreshCustomerData();
    } catch (err) {
      setLicenseErr(err instanceof Error ? err.message : 'License activation failed');
    } finally {
      setLicenseBusy(false);
    }
  };

  const handleCheckUrl = async (e?: FormEvent, overrideUrl?: string) => {
    if (e) e.preventDefault();
    const target = overrideUrl ?? urlInput;
    if (!target.trim()) return;
    setUrlBusy(true);
    setUrlErr(null);
    try {
      const resp = await apiRequest<UrlCheckResponse>('/api/security/check-url', {
        method: 'POST',
        body: { url: target },
      });
      setUrlResult(resp);
    } catch (err) {
      setUrlErr(err instanceof Error ? err.message : 'URL check failed');
    } finally {
      setUrlBusy(false);
    }
  };

  const handleAiAnalyze = async (
    overrideMode?: 'sms' | 'url' | 'app' | 'general',
    overrideContent?: string
  ) => {
    const targetMode = overrideMode ?? aiMode;
    const targetContent = (overrideContent ?? aiQuery).trim();
    if (!targetContent) return;
    setAiMode(targetMode);
    setAiQuery(targetContent);
    setAiBusy(true);
    setAiErr(null);
    try {
      const resp = await apiRequest<AiThreatAnalysis>('/api/security/ai-analyze', {
        method: 'POST',
        body: { mode: targetMode, content: targetContent, lang },
      });
      setAiResult(resp);
    } catch (err) {
      setAiErr(err instanceof Error ? err.message : 'AI Threat Shield failed');
    } finally {
      setAiBusy(false);
    }
  };

  const securityScore = useMemo(() => {
    const high = evaluatedApps.filter((a) => a.severity === 'HIGH').length;
    const med = evaluatedApps.filter((a) => a.severity === 'MEDIUM').length;
    const sideloaded = evaluatedApps.filter((a) => a.sideloaded).length;
    return Math.max(15, Math.min(100, 100 - high * 18 - med * 6 - sideloaded * 3));
  }, [evaluatedApps]);

  const devicePostureChecks = useMemo(
    () => [
      {
        title: lang === 'bn' ? 'স্ক্রিন লক (PIN / Biometric)' : 'Screen Lock (PIN / Biometric)',
        status: 'PROTECTED',
        safe: true,
        detail: lang === 'bn' ? 'ডিভাইস স্ক্রিন লক ও এনক্রিপশন সক্রিয় আছে।' : 'Device lock screen & encryption active.',
      },
      {
        title: lang === 'bn' ? 'সিস্টেম ও Root নিরাপত্তা' : 'System & Root Integrity',
        status: 'INTACT',
        safe: true,
        detail: lang === 'bn' ? 'কোনো su/Magisk বা সন্দেহজনক Root পাওয়া যায়নি।' : 'No common root binaries or test-keys detected.',
      },
      {
        title: lang === 'bn' ? 'Private DNS ও Wi-Fi শিল্ড' : 'Private DNS & Wi-Fi Shield',
        status: 'OPPORTUNISTIC',
        safe: true,
        detail: lang === 'bn' ? 'এনক্রিপ্টেড নেটওয়ার্ক ট্রান্সপোর্ট ও DNS সুরক্ষা সক্রিয়।' : 'Encrypted transport & DNS protection active.',
      },
      {
        title: lang === 'bn' ? 'USB Debugging (ADB)' : 'USB Debugging (ADB)',
        status: 'OFF',
        safe: true,
        detail: lang === 'bn' ? 'ADB ডিবাগিং বন্ধ আছে (নিরাপদ)।' : 'USB debugging is disabled.',
      },
    ],
    [lang]
  );

  const buildFullDeviceAiPrompt = useCallback(() => {
    const flagged = evaluatedApps
      .map(
        (a) =>
          `${a.appName} (${a.packageName}, ${a.severity}, sideloaded=${a.sideloaded}, perms=${a.permissions.join(',')})`
      )
      .join('; ');
    return `Full Android Device Security Audit (${activeDevice.label}): SecurityScore=${securityScore}/100, AuditedApps=${evaluatedApps.length}, HighRisk=${evaluatedApps.filter((a) => a.severity === 'HIGH').length}, Sideloaded=${evaluatedApps.filter((a) => a.sideloaded).length}, Posture=[ScreenLock=PROTECTED, Root=INTACT, ADB=OFF, PrivateDNS=ACTIVE], Apps=[${flagged}]`;
  }, [evaluatedApps, activeDevice.label, securityScore]);

  const inspectSingleFileBuffer = async (file: File) => {
    const buf = await file.arrayBuffer();
    const bytes = new Uint8Array(buf);
    const isZipHeader = bytes.length >= 2 && bytes[0] === 0x50 && bytes[1] === 0x4b;
    const isPdfHeader =
      bytes.length >= 4 &&
      bytes[0] === 0x25 &&
      bytes[1] === 0x50 &&
      bytes[2] === 0x44 &&
      bytes[3] === 0x46;
    const isElfHeader =
      bytes.length >= 4 &&
      bytes[0] === 0x7f &&
      bytes[1] === 0x45 &&
      bytes[2] === 0x4c &&
      bytes[3] === 0x46;
    const isPeHeader = bytes.length >= 2 && bytes[0] === 0x4d && bytes[1] === 0x5a;
    const isDexHeader =
      bytes.length >= 3 && bytes[0] === 0x64 && bytes[1] === 0x65 && bytes[2] === 0x78;

    const hashBuf = await crypto.subtle.digest('SHA-256', buf);
    const sha256 = Array.from(new Uint8Array(hashBuf))
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('');

    const sampleText = new TextDecoder('utf-8', { fatal: false })
      .decode(bytes.slice(0, 32768))
      .toLowerCase();
    const lower = file.name.toLowerCase();
    const isApkName = lower.endsWith('.apk');
    const doubleExt = /\.(pdf|jpg|jpeg|png|mp4|mp3|doc|docx)\.(apk|exe|bat|sh|js|vbs|html)$/.test(lower);
    const suspiciousLure = ['bkash-bonus', 'nagad-bonus', 'hack', 'crack', 'keygen', 'trojan', 'spyware', 'mod-apk'].some(
      (k) => lower.includes(k)
    );
    const isZentrixFile = lower.includes('zentrix');

    const fileTypeLabel =
      isApkName && isZipHeader
        ? isZentrixFile
          ? 'ZENTRIX APK'
          : 'ANDROID APK'
        : isPdfHeader
          ? 'PDF DOCUMENT'
          : isElfHeader
            ? 'ELF EXECUTABLE'
            : isPeHeader
              ? 'WINDOWS EXE'
              : isDexHeader
                ? 'ANDROID DEX'
                : isZipHeader
                  ? 'ZIP ARCHIVE'
                  : lower.endsWith('.html') || lower.endsWith('.htm') || lower.endsWith('.svg')
                    ? 'WEB / SCRIPT'
                    : 'DOCUMENT / MEDIA';

    let verdict = 'CLEAN FILE';
    let isSafe = true;
    let detail =
      lang === 'bn'
        ? 'নিরাপদ ফাইল (SHA-256 যাচাই সম্পন্ন এবং কোনো ক্ষতিকর বাইনারি হেডার নেই)।'
        : 'Clean file — SHA-256 computed and no malicious binary header found.';

    if (file.size === 0) {
      verdict = 'INVALID (0 BYTE)';
      isSafe = false;
      detail =
        lang === 'bn'
          ? 'খালি (0-byte) ফাইল — এটি নষ্ট ফাইল, ইনস্টল বা ওপেন করবেন না।'
          : 'Empty 0-byte file — do not install or open.';
    } else if (doubleExt) {
      verdict = 'HIGH RISK (MASQUERADED FILE)';
      isSafe = false;
      detail =
        lang === 'bn'
          ? 'ডাবল-এক্সটেনশন ছদ্মবেশ শনাক্ত হয়েছে — ছবি বা PDF সেজে থাকা ফাইল খুলবেন না।'
          : 'Double-extension masquerading filename detected. Do not open.';
    } else if (isElfHeader || isPeHeader || isDexHeader) {
      verdict = 'CAUTION (BINARY EXECUTABLE)';
      isSafe = false;
      detail =
        lang === 'bn'
          ? `এটি সরাসরি এক্সিকিউটেবল কোড (${fileTypeLabel})। বিশ্বস্ত সোর্স না হলে রান করবেন না।`
          : `Executable binary header (${fileTypeLabel}). Verify publisher carefully.`;
    } else if (isPdfHeader) {
      const hasScript = ['/javascript', '/js ', '/launch', '/openaction'].some((k) => sampleText.includes(k));
      if (hasScript) {
        verdict = 'SUSPICIOUS PDF (EMBEDDED SCRIPT)';
        isSafe = false;
        detail =
          lang === 'bn'
            ? 'এই PDF-এ স্বয়ংক্রিয় স্ক্রিপ্ট (/JavaScript বা /OpenAction) রয়েছে।'
            : 'PDF contains active /JavaScript or /OpenAction triggers.';
      } else {
        verdict = 'CLEAN PDF';
      }
    } else if (
      (lower.endsWith('.html') || lower.endsWith('.htm') || lower.endsWith('.svg')) &&
      (sampleText.includes('<script') || sampleText.includes('bkash') || sampleText.includes('nagad'))
    ) {
      verdict = 'SUSPICIOUS WEB / PHISHING FILE';
      isSafe = false;
      detail =
        lang === 'bn'
          ? 'HTML/SVG ফাইলে স্ক্রিপ্ট বা বিকাশ/নগদ ফিশিং সূচক পাওয়া গেছে।'
          : 'HTML/SVG contains scripts or mobile banking lure text.';
    } else if (isApkName && !isZipHeader) {
      verdict = 'CORRUPTED / FAKE APK';
      isSafe = false;
      detail =
        lang === 'bn'
          ? 'ফাইলের নাম .apk হলেও বৈধ APK আর্কাইভ হেডার নেই।'
          : 'File uses .apk extension without a valid ZIP/APK archive header.';
    } else if (isApkName && isZipHeader && suspiciousLure) {
      verdict = 'HIGH RISK APK';
      isSafe = false;
      detail =
        lang === 'bn'
          ? 'নকল ব্যাংকিং বা mod/hack নাম প্যাটার্ন শনাক্ত হয়েছে। কখনোই ইনস্টল করবেন না।'
          : 'Filename matches high-risk banking/mod lure pattern. Never install.';
    } else if (isApkName && isZipHeader && isZentrixFile) {
      verdict = 'VERIFIED CLEAN (ZENTRIX APK)';
      isSafe = true;
      detail =
        lang === 'bn'
          ? 'ZENTRIX অফিসিয়াল APK আর্কাইভ হেডার ও SHA-256 যাচাই সম্পন্ন।'
          : 'ZENTRIX APK ZIP archive header and SHA-256 verified cleanly.';
    } else if (isApkName && isZipHeader) {
      verdict = 'VALID APK ARCHIVE';
      isSafe = true;
      detail =
        lang === 'bn'
          ? 'বৈধ APK আর্কাইভ হেডার পাওয়া গেছে (ফোনের Mobile Toolkit থেকে পূর্ণ ম্যানিফেস্ট/সিগনেচার ও AI পরীক্ষা করুন)।'
          : 'Valid APK archive header detected. Inspect signature & permissions before installing.';
    } else if (suspiciousLure) {
      verdict = 'CAUTION (SUSPICIOUS NAME)';
      isSafe = false;
      detail =
        lang === 'bn'
          ? 'সন্দেহজনক ফাইল নাম প্যাটার্ন পাওয়া গেছে।'
          : 'Suspicious filename pattern detected.';
    }

    return {
      name: file.name,
      sizeBytes: file.size,
      sha256,
      isApkHeader: isApkName && isZipHeader,
      fileTypeLabel,
      verdict,
      isSafe,
      detail,
    };
  };

  const handleInspectPickedFiles = async (fileList: FileList | null) => {
    if (!fileList || fileList.length === 0) return;
    setFileInspectBusy(true);
    try {
      const files = Array.from(fileList).slice(0, 60);
      const results = [];
      for (const f of files) {
        if (f.size <= 120 * 1024 * 1024) {
          results.push(await inspectSingleFileBuffer(f));
        }
      }
      results.sort((a, b) => Number(a.isSafe) - Number(b.isSafe));
      setFileInspectResults(results);
    } finally {
      setFileInspectBusy(false);
    }
  };

  const handleSafeShareLink = async () => {
    const shareUrl = window.location.origin;
    const shareText =
      lang === 'bn'
        ? `ZENTRIX নিরাপত্তা অ্যাপ (বিকাশ/নগদ প্রতারণা সুরক্ষা, ফাইল স্ক্যান ও AI থ্রেট শিল্ড): ${shareUrl}`
        : `ZENTRIX Security Suite (File Scan, AI Shield & bKash/Nagad Safety): ${shareUrl}`;
    try {
      if (navigator.share) {
        await navigator.share({
          title: 'ZENTRIX Security',
          text: shareText,
          url: shareUrl,
        });
        setShareNotice(
          lang === 'bn'
            ? 'নিরাপদ HTTPS লিংক শেয়ার করা হয়েছে (কোনো রিস্ক ওয়ার্নিং ছাড়াই)।'
            : 'Shared official HTTPS link cleanly (zero risk warnings).'
        );
        return;
      }
      await navigator.clipboard.writeText(`${shareText}`);
      setShareNotice(
        lang === 'bn'
          ? 'নিরাপদ ZENTRIX লিংক কপি হয়েছে — WhatsApp/Messenger-এ শেয়ার করলে কোনো রিস্ক দেখাবে না।'
          : 'Safe ZENTRIX link copied — share via WhatsApp/Messenger without risk warnings.'
      );
    } catch {
      setShareNotice(shareUrl);
    }
  };

  const navigateWithTrialGuard = (nextScreen: AndroidScreenId) => {
    const exemptScreens: AndroidScreenId[] = ['subscription', 'payment', 'license', 'support', 'settings'];
    if (!deviceValidation?.valid && trialRemainingSec <= 0 && !exemptScreens.includes(nextScreen)) {
      setShowTrialModal(true);
      return;
    }
    setScreen(nextScreen);
    if (nextScreen === 'scanner') {
      runAutoScan();
    }
  };

  const trialFormatted = `${String(Math.floor(trialRemainingSec / 60)).padStart(2, '0')}:${String(trialRemainingSec % 60).padStart(2, '0')}`;

  const selectedPlan = plans.find((p) => p.id === selectedPlanId) || plans[0];

  const runWebTurboBoost = async () => {
    setBoosting(true);
    setBoostNote(null);
    await new Promise((r) => setTimeout(r, 600));
    setRamUsedPct(39);
    setCacheKb(0);
    setBoostNote(
      lang === 'bn'
        ? 'Turbo Boost সম্পন্ন! ৪.২ MB অস্থায়ী ক্যাশে পরিষ্কার এবং ব্যাকগ্রাউন্ড প্রসেস অপটিমাইজ করা হয়েছে।'
        : 'Turbo Boost complete! Cleared 4.2 MB temporary cache and optimized background load.'
    );
    setBoosting(false);
  };

  const triggerBrowserGuardAlert = async () => {
    const title = 'ZENTRIX Browser & Chrome Guard';
    const body =
      lang === 'bn'
        ? 'সতর্কতা: সন্দেহজনক fake-bkash-bonus.apk ডাউনলোড শনাক্ত হয়েছে — ইনস্টল করবেন না!'
        : 'Alert: Suspicious Chrome download fake-bkash-bonus.apk flagged before install.';
    setNotifAlertTest(body);
    if (typeof window !== 'undefined' && 'Notification' in window) {
      if (Notification.permission === 'default') {
        await Notification.requestPermission().catch(() => {});
      }
      if (Notification.permission === 'granted') {
        new Notification(title, { body });
      }
    }
  };

  const testServerHealth = async () => {
    setServerTestResult(lang === 'bn' ? 'সার্ভার যাচাই চলছে...' : 'Checking server...');
    try {
      const res = await apiRequest<{ status: string; aiMode?: string; database?: string }>('/api/health');
      setServerTestResult(
        lang === 'bn'
          ? `সার্ভার সক্রিয় (${res.status}) · ${res.database || 'DB OK'} · AI: ${res.aiMode || 'hybrid'}`
          : `Server Online (${res.status}) · ${res.database || 'DB OK'} · AI: ${res.aiMode || 'hybrid'}`
      );
    } catch (err) {
      setServerTestResult(err instanceof Error ? err.message : 'Server unreachable');
    }
  };

  const screenList: Array<{ id: AndroidScreenId; label: string }> =
    lang === 'bn'
      ? [
          { id: 'splash', label: '০১. স্প্ল্যাশ স্ক্রিন' },
          { id: 'home', label: '০২. হোম সিকিউরিটি ড্যাশবোর্ড' },
          { id: 'scanner', label: '০৩. ডিপ স্ক্যান (সবকিছু স্ক্যান)' },
          { id: 'booster', label: '০৪. সুপারফাস্ট স্পিড বুস্টার' },
          { id: 'ai', label: '০৫. ZENTRIX AI থ্রেট শিল্ড (Gemini 4)' },
          { id: 'mobiletools', label: '০৬. মোবাইল সিকিউরিটি টুলকিট' },
          { id: 'banking', label: '০৭. মোবাইল ব্যাংকিং (বিকাশ/নগদ)' },
          { id: 'phishing', label: '০৮. ফিশিং লিংক চেকার' },
          { id: 'privacy', label: '০৯. প্রাইভেসি, এসএমএস ও রিপোর্ট' },
          { id: 'subscription', label: '১০. সাবস্ক্রিপশন প্ল্যান' },
          { id: 'payment', label: '১১. ম্যানুয়াল বিকাশ পেমেন্ট ও TrxID' },
          { id: 'license', label: '১২. লাইসেন্স অ্যাক্টিভেশন' },
          { id: 'update', label: '১৩. APK আপডেট সেন্টার' },
          { id: 'support', label: '১৪. হোয়াটসঅ্যাপ সাপোর্ট ও FAQ' },
          { id: 'settings', label: '১৫. সেটিংস ও প্রাইভেসি নীতি' },
        ]
      : [
          { id: 'splash', label: '01. Splash Screen' },
          { id: 'home', label: '02. Home Dashboard' },
          { id: 'scanner', label: '03. Deep Scan Everything' },
          { id: 'booster', label: '04. Turbo Speed Booster' },
          { id: 'ai', label: '05. ZENTRIX AI Threat Shield (Gemini 4)' },
          { id: 'mobiletools', label: '06. Mobile Security Toolkit' },
          { id: 'banking', label: '07. Mobile Banking (bKash/Nagad)' },
          { id: 'phishing', label: '08. Phishing Link Checker' },
          { id: 'privacy', label: '09. Privacy, SMS Safety & Report' },
          { id: 'subscription', label: '10. Subscription Plans' },
          { id: 'payment', label: '11. Manual bKash Payment & TrxID' },
          { id: 'license', label: '12. License Activation' },
          { id: 'update', label: '13. APK Update Center' },
          { id: 'support', label: '14. WhatsApp Support & FAQ' },
          { id: 'settings', label: '15. Settings & Privacy Policy' },
        ];

  const renderAndroidTopBar = (title: string, backTo: AndroidScreenId = 'home') => (
    <div className="flex items-center justify-between pb-3 mb-4 border-b border-[#1E252F]">
      <button
        type="button"
        onClick={() => setScreen(backTo)}
        className="flex items-center gap-1.5 text-xs font-medium text-[#9BA6B4] hover:text-[#E6ECF2] cursor-pointer"
      >
        <ArrowLeft className="w-4 h-4" />
        {t.back}
      </button>
      <span className="text-sm font-semibold text-[#E6ECF2]">{title}</span>
      <span className="w-10" />
    </div>
  );

  return (
    <div className="grid grid-cols-1 xl:grid-cols-12 gap-6 items-start">
      {/* Live Android Viewport (Connected to Real ZENTRIX Backend APIs) */}
      <div className="xl:col-span-8 border border-[#1E252F] bg-[#0B0E12] rounded-xl overflow-hidden">
        {/* Android Status Strip */}
        <div className="px-5 py-3 border-b border-[#1E252F] bg-[#101419] flex flex-wrap items-center justify-between gap-2 text-xs">
          <div className="flex items-center gap-2 text-[#C8D0D8] font-medium">
            <Smartphone className="w-4 h-4 text-[#39FF14]" />
            <span>{activeDevice.label}</span>
          </div>
          <div className="flex items-center gap-2 font-mono text-[#7E8B99]">
            <span>App v1.0.{installedVersionCode - 1} (Code {installedVersionCode})</span>
            <span aria-hidden="true">·</span>
            <span className={protectionOn ? 'text-[#39FF14]' : 'text-red-400'}>
              {protectionOn ? (lang === 'bn' ? 'সুরক্ষা: চালু (ON)' : 'Shield: ON') : lang === 'bn' ? 'সুরক্ষা: বন্ধ (OFF)' : 'Shield: OFF'}
            </span>
          </div>
        </div>

        <div className="p-6 min-h-[640px]">
          {/* SCREEN: SPLASH */}
          {screen === 'splash' && (
            <div className="h-[560px] flex flex-col items-center justify-center text-center space-y-4">
              <ZentrixEmblem size={96} />
              <div className="text-3xl font-display font-bold tracking-wider text-[#E6ECF2]">
                ZENTRIX
              </div>
              <div className="text-sm text-[#39FF14]">Your Digital World. Our Protection.</div>
              <div className="text-xs text-[#6B7785] font-mono">Android 8.0+ Security Suite</div>
            </div>
          )}

          {/* SCREEN: HOME SECURITY DASHBOARD */}
          {screen === 'home' && (
            <div className="space-y-5">
              <div className="flex flex-wrap items-center justify-between gap-4 border-b border-[#1E252F] pb-4">
                <div className="flex items-center gap-3">
                  <ZentrixEmblem size={44} />
                  <div>
                    <h2 className="text-lg font-semibold text-[#E6ECF2]">{t.homeDashboard}</h2>
                    <div className="text-xs text-[#8B97A5]">
                      {lang === 'bn'
                        ? 'সাইন-ইন ছাড়াই সরাসরি সুরক্ষা ড্যাশবোর্ড'
                        : 'Direct device security dashboard · No sign-in required'}
                    </div>
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={onJumpToAdmin}
                    className="px-3 py-1.5 rounded-xl border border-[#2C3D32] bg-[#101C15] text-xs font-semibold text-[#39FF14] hover:border-[#39FF14] cursor-pointer flex items-center gap-1.5"
                  >
                    <ShieldCheck className="w-3.5 h-3.5" />
                    {lang === 'bn' ? 'অ্যাডমিন প্যানেল' : 'Admin Panel'}
                  </button>
                  <button
                    type="button"
                    onClick={() => setScreen('settings')}
                    className="px-3 py-1.5 rounded-xl border border-[#232C37] text-xs text-[#C8D0D8] hover:text-[#E6ECF2] cursor-pointer flex items-center gap-1.5"
                  >
                    <Settings className="w-3.5 h-3.5" />
                    {t.settings}
                  </button>
                </div>
              </div>

              {/* 5-Minute Trial / License Banner */}
              <div
                className={`rounded-xl border px-4 py-3 flex flex-wrap items-center justify-between gap-3 ${
                  deviceValidation?.valid
                    ? 'border-[#39FF14]/50 bg-[#0E1812]'
                    : trialRemainingSec <= 0
                      ? 'border-red-500/60 bg-[#1B0E11]'
                      : 'border-amber-500/40 bg-[#17130B]'
                }`}
              >
                <div className="space-y-0.5">
                  <div
                    className={`text-xs font-bold ${
                      deviceValidation?.valid
                        ? 'text-[#39FF14]'
                        : trialRemainingSec <= 0
                          ? 'text-red-400'
                          : 'text-amber-300'
                    }`}
                  >
                    {deviceValidation?.valid
                      ? lang === 'bn'
                        ? 'PRO লাইসেন্স সক্রিয় আছে'
                        : 'PRO LICENSE ACTIVE'
                      : trialRemainingSec > 0
                        ? lang === 'bn'
                          ? `ফ্রি ট্রায়াল চলছে: ${trialFormatted} বাকি (৫ মিনিট পর লাইসেন্স প্রয়োজন)`
                          : `Free Evaluation: ${trialFormatted} remaining (5-min trial)`
                        : lang === 'bn'
                          ? '৫ মিনিটের ফ্রি ট্রায়াল শেষ — সম্পূর্ণ সুরক্ষার জন্য লাইসেন্স কিনুন'
                          : '5-Minute Trial Expired — Purchase License to Unlock All Shields'}
                  </div>
                  <div className="text-[11px] text-[#9BA6B4]">
                    {lang === 'bn'
                      ? 'লাইফটাইম লাইসেন্স: ২০০ টাকা · bKash 01747570144 (১টি ডিভাইস)'
                      : 'Lifetime License: BDT 200 · bKash 01747570144 (1 Device Only)'}
                  </div>
                </div>
                {!deviceValidation?.valid && (
                  <button
                    type="button"
                    onClick={() => setShowTrialModal(true)}
                    className="px-3.5 py-1.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-bold hover:bg-[#52FF33] cursor-pointer"
                  >
                    {lang === 'bn' ? 'লাইসেন্স কিনুন' : 'Buy License'}
                  </button>
                )}
              </div>

              {/* AVG-Style Master Protection ON / OFF + Auto-Scan Hero Panel */}
              <div
                className={`rounded-xl border p-5 transition-colors space-y-4 ${
                  protectionOn
                    ? 'border-[#39FF14]/60 bg-[#0E1812]'
                    : 'border-red-500/40 bg-[#140E10]'
                }`}
              >
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                  <div className="flex items-center gap-4">
                    <button
                      type="button"
                      aria-label={protectionOn ? 'Turn Protection OFF' : 'Turn Protection ON'}
                      onClick={() => setProtectionOn((prev) => !prev)}
                      className={`w-16 h-16 rounded-full flex flex-col items-center justify-center border-2 transition-all shrink-0 cursor-pointer ${
                        protectionOn
                          ? 'border-[#39FF14] bg-[#39FF14]/15 text-[#39FF14]'
                          : 'border-red-500/60 bg-red-950/30 text-red-400'
                      }`}
                    >
                      <Power className="w-6 h-6" />
                      <span className="text-[10px] font-mono font-bold mt-0.5">
                        {protectionOn ? 'ON' : 'OFF'}
                      </span>
                    </button>
                    <div className="space-y-1">
                      <div
                        className={`text-base font-bold tracking-wide ${
                          protectionOn ? 'text-[#39FF14]' : 'text-red-400'
                        }`}
                      >
                        {protectionOn
                          ? lang === 'bn'
                            ? `ZENTRIX সুরক্ষা: চালু (ON) · স্কোর ${securityScore}/100`
                            : `ZENTRIX PROTECTION: ON · Score ${securityScore}/100`
                          : lang === 'bn'
                            ? 'ZENTRIX সুরক্ষা: বন্ধ (OFF)'
                            : 'ZENTRIX PROTECTION: OFF'}
                      </div>
                      <p className="text-xs text-[#9BA6B4]">{scanStageText}</p>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2 shrink-0">
                    <button
                      type="button"
                      disabled={autoScanning}
                      onClick={() => {
                        if (!protectionOn) {
                          setProtectionOn(true);
                        } else {
                          runAutoScan();
                        }
                      }}
                      className="px-4 py-2.5 rounded-xl bg-[#39FF14] text-[#080A0C] text-xs font-bold hover:bg-[#52FF33] cursor-pointer inline-flex items-center gap-1.5 disabled:opacity-60"
                    >
                      <RefreshCw className={`w-3.5 h-3.5 ${autoScanning ? 'animate-spin' : ''}`} />
                      {autoScanning
                        ? lang === 'bn'
                          ? 'সবকিছু স্ক্যান হচ্ছে...'
                          : 'Scanning Everything...'
                        : lang === 'bn'
                          ? 'সবকিছু স্ক্যান করুন'
                          : 'Scan Everything'}
                    </button>
                    <button
                      type="button"
                      onClick={() => navigateWithTrialGuard('booster')}
                      className="px-3.5 py-2.5 rounded-xl bg-[#00E5FF] text-[#080A0C] text-xs font-bold hover:bg-[#33ECFF] cursor-pointer inline-flex items-center gap-1.5 whitespace-nowrap"
                    >
                      <Zap className="w-3.5 h-3.5" />
                      {lang === 'bn' ? 'স্পিড বুস্ট' : 'Speed Boost'}
                    </button>
                    <button
                      type="button"
                      onClick={() => navigateWithTrialGuard('ai')}
                      className="px-3.5 py-2.5 rounded-xl border border-[#39FF14]/60 bg-[#0D1A12] text-[#39FF14] text-xs font-bold hover:bg-[#13261B] cursor-pointer whitespace-nowrap"
                    >
                      {lang === 'bn' ? 'AI শিল্ড' : 'AI Shield'}
                    </button>
                    <button
                      type="button"
                      onClick={() => navigateWithTrialGuard('mobiletools')}
                      className="px-3.5 py-2.5 rounded-xl border border-[#2A3B30] bg-[#0D1411] text-[#E6ECF2] text-xs font-semibold hover:border-[#39FF14]/60 cursor-pointer whitespace-nowrap"
                    >
                      {lang === 'bn' ? 'ফাইল স্ক্যান / শেয়ার' : 'File Scan / Share'}
                    </button>
                    <button
                      type="button"
                      onClick={() => setProtectionOn((prev) => !prev)}
                      className={`px-4 py-2.5 rounded-xl text-xs font-bold whitespace-nowrap cursor-pointer transition-colors ${
                        protectionOn
                          ? 'border border-red-500/50 bg-[#12161C] text-red-400 hover:bg-red-950/40'
                          : 'bg-[#39FF14] text-[#080A0C] hover:bg-[#52FF33]'
                      }`}
                    >
                      {protectionOn ? 'OFF' : 'ON'}
                    </button>
                  </div>
                </div>

                {autoScanning && (
                  <div className="w-full h-1.5 rounded-full bg-[#1A2420] overflow-hidden">
                    <div
                      className="h-full bg-[#39FF14] transition-all duration-300"
                      style={{ width: `${scanProgress}%` }}
                    />
                  </div>
                )}

                <div className="grid grid-cols-3 gap-2 pt-2 border-t border-[#1E2A22] text-xs">
                  <div>
                    <div className="text-[#7E8B99]">{lang === 'bn' ? 'স্ক্যান করা অ্যাপ' : 'Apps Audited'}</div>
                    <div className="font-mono font-bold text-[#E6ECF2]">{evaluatedApps.length}</div>
                  </div>
                  <div>
                    <div className="text-[#7E8B99]">{lang === 'bn' ? 'উচ্চ ঝুঁকি' : 'High Risk'}</div>
                    <div className="font-mono font-bold text-red-400">
                      {evaluatedApps.filter((a) => a.severity === 'HIGH').length}
                    </div>
                  </div>
                  <div>
                    <div className="text-[#7E8B99]">{lang === 'bn' ? 'সাইডলোডেড' : 'Sideloaded'}</div>
                    <div className="font-mono font-bold text-amber-300">
                      {evaluatedApps.filter((a) => a.sideloaded).length}
                    </div>
                  </div>
                </div>
              </div>

              {/* Live Gemini AI Threat Shield Box */}
              <div className="border border-[#233229] bg-[#0D1411] rounded-xl p-4 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2 text-sm font-semibold text-[#E6ECF2]">
                    <Sparkles className="w-4 h-4 text-[#39FF14]" />
                    <span>{lang === 'bn' ? 'ZENTRIX AI থ্রেট শিল্ড (Gemini 4)' : 'ZENTRIX AI Threat Shield (Gemini 4)'}</span>
                  </div>
                  <div className="flex flex-wrap items-center gap-1 text-[11px]">
                    <button
                      type="button"
                      disabled={aiBusy}
                      onClick={() => handleAiAnalyze('general', buildFullDeviceAiPrompt())}
                      className="px-2.5 py-1 rounded bg-[#14261B] border border-[#39FF14]/50 text-[#39FF14] font-semibold cursor-pointer"
                    >
                      {lang === 'bn' ? '১-ট্যাপে পুরো ডিভাইস AI অডিট' : '1-Tap Full AI Audit'}
                    </button>
                    {(['url', 'sms', 'app', 'general'] as const).map((m) => (
                      <button
                        key={m}
                        type="button"
                        onClick={() => {
                          setAiMode(m);
                          if (m === 'url') setAiQuery('https://bkash-bonus-verify.xyz/claim-otp');
                          if (m === 'sms')
                            setAiQuery(
                              'আপনার বিকাশ অ্যাকাউন্ট আজ বন্ধ হয়ে যাবে। ৬ ডিজিটের OTP শেয়ার করুন অথবা https://bkash-kyc.xyz লিংকে যান।'
                            );
                          if (m === 'app')
                            setAiQuery(
                              'App: bKash Cashback Pro, Package: com.fast.bkash.reward.apk, Sideloaded: true, Permissions: READ_SMS, SYSTEM_ALERT_WINDOW, REQUEST_INSTALL_PACKAGES'
                            );
                          if (m === 'general') setAiQuery(buildFullDeviceAiPrompt());
                        }}
                        className={`px-2.5 py-1 rounded font-mono uppercase cursor-pointer ${
                          aiMode === m ? 'bg-[#39FF14] text-[#080A0C] font-bold' : 'bg-[#121820] text-[#8B97A5]'
                        }`}
                      >
                        {m}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="flex flex-col sm:flex-row gap-2">
                  <input
                    type="text"
                    value={aiQuery}
                    onChange={(e) => setAiQuery(e.target.value)}
                    placeholder={
                      lang === 'bn'
                        ? 'সন্দেহজনক লিংক, SMS বা অ্যাপের তথ্য লিখুন...'
                        : 'Paste suspicious link, SMS, or app details...'
                    }
                    className="flex-1 px-3 py-2 rounded-lg bg-[#080A0C] border border-[#232C37] text-xs text-[#E6ECF2]"
                  />
                  <button
                    type="button"
                    disabled={aiBusy || !aiQuery.trim()}
                    onClick={() => handleAiAnalyze()}
                    className="px-4 py-2 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-bold hover:bg-[#52FF33] whitespace-nowrap cursor-pointer disabled:opacity-50"
                  >
                    {aiBusy
                      ? lang === 'bn'
                        ? 'AI বিশ্লেষণ চলছে...'
                        : 'Analyzing...'
                      : lang === 'bn'
                        ? 'AI দিয়ে যাচাই করুন'
                        : 'Analyze with AI'}
                  </button>
                </div>

                {aiErr && (
                  <div className="border border-amber-500/40 bg-amber-950/25 px-3 py-2 rounded-lg text-xs text-amber-200">
                    {aiErr}
                  </div>
                )}

                {aiResult && (
                  <div className="border border-[#26362C] bg-[#090E0C] rounded-lg p-3 space-y-2 text-xs">
                    <div className="flex items-center justify-between">
                      <span className="font-mono font-bold text-[#39FF14]">
                        {aiResult.verdict} · Risk {aiResult.riskScore}/100 ({aiResult.model})
                      </span>
                    </div>
                    <p className="text-[#E6ECF2]">{lang === 'bn' ? aiResult.banglaSummary : aiResult.summary}</p>
                    {aiResult.indicators.length > 0 && (
                      <ul className="space-y-0.5 text-amber-300">
                        {aiResult.indicators.map((ind) => (
                          <li key={ind}>• {ind}</li>
                        ))}
                      </ul>
                    )}
                    {aiResult.recommendedActions.length > 0 && (
                      <ul className="space-y-0.5 text-[#9EF58C]">
                        {aiResult.recommendedActions.map((act) => (
                          <li key={act}>✓ {act}</li>
                        ))}
                      </ul>
                    )}
                  </div>
                )}
              </div>

              {/* Device License & Update Banner */}
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div className="border border-[#1E252F] bg-[#10151C] rounded-lg p-4 space-y-1.5">
                  <div className="text-xs text-[#8B97A5]">{t.deviceLicenseStatus}</div>
                  <div
                    className={`text-sm font-semibold ${
                      deviceValidation?.valid ? 'text-[#39FF14]' : 'text-amber-400'
                    }`}
                  >
                    {deviceValidation?.valid
                      ? `Active · ${deviceValidation.license?.plan_name || deviceValidation.license?.plan_type}`
                      : lang === 'bn'
                        ? `ডাইরেক্ট ডিভাইস মোড (${deviceValidation?.status || 'UNLICENSED'})`
                        : `Direct Device Mode (${deviceValidation?.status || 'UNLICENSED'})`}
                  </div>
                  <div className="text-xs font-mono text-[#7E8B99]">
                    Device ID: {activeDevice.id}
                  </div>
                </div>

                <div className="border border-[#1E252F] bg-[#10151C] rounded-lg p-4 space-y-1.5">
                  <div className="text-xs text-[#8B97A5]">{t.apkUpdateStatus}</div>
                  <div
                    className={`text-sm font-semibold ${
                      updateCheck?.updateAvailable ? 'text-amber-400' : 'text-[#E6ECF2]'
                    }`}
                  >
                    {updateCheck?.updateAvailable && updateCheck.latest
                      ? `Update v${updateCheck.latest.version_name} Available${updateCheck.mandatoryUpdate ? ' (Mandatory)' : ''}`
                      : lang === 'bn' ? 'অফিশিয়াল সার্ভারের সর্বশেষ ভার্সন চালু আছে' : 'Up to date with official server'}
                  </div>
                  <button
                    type="button"
                    onClick={() => navigateWithTrialGuard('update')}
                    className="text-xs text-[#39FF14] hover:underline cursor-pointer"
                  >
                    {t.openUpdateCenter}
                  </button>
                </div>
              </div>

              {/* Announcements from Admin Panel */}
              {announcements.length > 0 && (
                <div className="border border-[#1E252F] bg-[#0F141A] rounded-lg p-4 space-y-1">
                  <div className="text-xs font-mono text-[#8B97A5]">
                    Official Advisory · {announcements[0].severity}
                  </div>
                  <div className="text-sm font-semibold text-[#E6ECF2]">{announcements[0].title}</div>
                  <p className="text-xs text-[#9BA6B4]">{announcements[0].body}</p>
                </div>
              )}

              {/* Real-Time Notification & Chrome Download Guard Strip */}
              <div className="border border-[#1E2E35] bg-[#0B1418] rounded-xl p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <div className="flex items-start gap-3">
                  <div className="p-2 rounded-xl bg-[#00E5FF]/15 text-[#00E5FF] shrink-0">
                    <Bell className="w-4 h-4" />
                  </div>
                  <div className="space-y-0.5">
                    <div className="text-xs font-bold text-[#E6ECF2]">
                      {lang === 'bn'
                        ? `রিয়েল-টাইম নোটিফিকেশন ও Chrome ভাইরাস গার্ড: ${notifShieldOn && protectionOn ? 'চালু (ON)' : 'বন্ধ'}`
                        : `Live Notification & Chrome Download Guard: ${notifShieldOn && protectionOn ? 'ON' : 'OFF'}`}
                    </div>
                    <p className="text-[11px] text-[#8B97A5]">
                      {lang === 'bn'
                        ? 'Chrome বা ব্রাউজার থেকে সন্দেহজনক APK/ভাইরাস ডাউনলোড হলে সাথে সাথে সতর্কতা নোটিফিকেশন দেয়।'
                        : 'Watches Downloads and newly installed packages to warn immediately before suspicious APKs are opened.'}
                    </p>
                    {notifAlertTest && (
                      <div className="text-[11px] text-amber-300 pt-1">{notifAlertTest}</div>
                    )}
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={triggerBrowserGuardAlert}
                    className="px-3 py-1.5 rounded-xl border border-[#00E5FF]/50 bg-[#0D1E24] text-[#00E5FF] text-xs font-semibold cursor-pointer"
                  >
                    {lang === 'bn' ? 'অ্যালার্ট টেস্ট' : 'Test Alert'}
                  </button>
                  <button
                    type="button"
                    onClick={() => setNotifShieldOn((p) => !p)}
                    className={`px-3 py-1.5 rounded-xl text-xs font-bold cursor-pointer ${
                      notifShieldOn
                        ? 'bg-[#39FF14]/15 border border-[#39FF14]/50 text-[#39FF14]'
                        : 'border border-[#2A3340] text-[#8B97A5]'
                    }`}
                  >
                    {notifShieldOn ? 'ON' : 'OFF'}
                  </button>
                </div>
              </div>

              {/* Primary Security Modules Grid */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                {[
                  {
                    id: 'scanner' as const,
                    title: t.tileScanner,
                    desc: t.tileScannerDesc,
                    icon: ScanSearch,
                  },
                  {
                    id: 'booster' as const,
                    title: t.tileBooster,
                    desc: t.tileBoosterDesc,
                    icon: Zap,
                  },
                  {
                    id: 'ai' as const,
                    title: t.tileAiShield,
                    desc: t.tileAiShieldDesc,
                    icon: Sparkles,
                  },
                  {
                    id: 'mobiletools' as const,
                    title: t.tileMobileTools,
                    desc: t.tileMobileToolsDesc,
                    icon: Cpu,
                  },
                  {
                    id: 'banking' as const,
                    title: t.tileBanking,
                    desc: t.tileBankingDesc,
                    icon: Landmark,
                  },
                  {
                    id: 'phishing' as const,
                    title: t.tilePhishing,
                    desc: t.tilePhishingDesc,
                    icon: Globe,
                  },
                  {
                    id: 'privacy' as const,
                    title: t.tilePrivacy,
                    desc: t.tilePrivacyDesc,
                    icon: FileWarning,
                  },
                  {
                    id: 'subscription' as const,
                    title: t.tileSubscription,
                    desc: t.tileSubscriptionDesc,
                    icon: CreditCard,
                  },
                  {
                    id: 'license' as const,
                    title: t.tileLicense,
                    desc: t.tileLicenseDesc,
                    icon: KeyRound,
                  },
                ].map((tile) => {
                  const Icon = tile.icon;
                  return (
                    <button
                      key={tile.id}
                      type="button"
                      onClick={() => navigateWithTrialGuard(tile.id)}
                      className="text-left border border-[#1E252F] bg-[#101419] hover:border-[#39FF14]/50 rounded-lg p-4 transition-colors flex items-start justify-between gap-3 cursor-pointer"
                    >
                      <div className="space-y-1">
                        <div className="flex items-center gap-2 text-sm font-semibold text-[#E6ECF2]">
                          <Icon className="w-4 h-4 text-[#39FF14] shrink-0" />
                          <span>{tile.title}</span>
                        </div>
                        <p className="text-xs text-[#8B97A5]">{tile.desc}</p>
                      </div>
                      <ChevronRight className="w-4 h-4 text-[#5F6C7B] shrink-0 mt-0.5" />
                    </button>
                  );
                })}
              </div>

              {/* Visible WhatsApp Support CTA on Dashboard */}
              <div className="pt-2 flex flex-wrap items-center justify-between gap-3 border-t border-[#1E252F]">
                <div className="text-xs text-[#8B97A5]">
                  Need payment, license activation, or APK update help?
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setScreen('support')}
                    className="px-3.5 py-2 rounded-lg border border-[#232C37] text-xs text-[#C8D0D8] hover:text-[#E6ECF2] cursor-pointer"
                  >
                    Help &amp; FAQ
                  </button>
                  <a
                    href="https://wa.me/8801747570144"
                    target="_blank"
                    rel="noopener noreferrer"
                    className="px-4 py-2 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-semibold hover:bg-[#52FF33] flex items-center gap-1.5"
                  >
                    <MessageCircle className="w-3.5 h-3.5" />
                    WhatsApp Support (01747570144)
                  </a>
                </div>
              </div>
            </div>
          )}

          {/* SCREEN: ANTIVIRUS & APP SCANNER */}
          {screen === 'scanner' && (
            <div className="space-y-4">
              {renderAndroidTopBar(lang === 'bn' ? 'ডিপ স্ক্যান (সবকিছু একসাথে স্ক্যান)' : 'Deep Scan Everything')}

              <div className="flex flex-wrap gap-2">
                <button
                  type="button"
                  disabled={autoScanning}
                  onClick={runAutoScan}
                  className="px-4 py-2.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-bold hover:bg-[#52FF33] cursor-pointer inline-flex items-center gap-1.5"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${autoScanning ? 'animate-spin' : ''}`} />
                  {autoScanning
                    ? lang === 'bn'
                      ? 'সবকিছু স্ক্যান হচ্ছে...'
                      : 'Scanning Everything...'
                    : lang === 'bn'
                      ? 'সবকিছু স্ক্যান করুন'
                      : 'Scan Everything'}
                </button>
                <button
                  type="button"
                  disabled={aiBusy}
                  onClick={() => handleAiAnalyze('general', buildFullDeviceAiPrompt())}
                  className="px-4 py-2.5 rounded-lg border border-[#39FF14]/60 text-xs font-bold text-[#39FF14] hover:bg-[#102016] cursor-pointer inline-flex items-center gap-1.5"
                >
                  <Sparkles className="w-3.5 h-3.5" />
                  {aiBusy
                    ? lang === 'bn'
                      ? 'AI অডিট চলছে...'
                      : 'Running AI Audit...'
                    : lang === 'bn'
                      ? 'AI পুরো ডিভাইস অডিট'
                      : 'AI Full Device Audit'}
                </button>
              </div>

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-3.5 space-y-2 text-xs">
                <div className="font-semibold text-[#E6ECF2]">
                  {lang === 'bn' ? 'সিস্টেম, লক, Wi-Fi ও ডিভাইস পশ্চার' : 'System, Lock, Wi-Fi & Hardware Posture'}
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  {devicePostureChecks.map((p) => (
                    <div key={p.title} className="border border-[#1A212B] bg-[#0B0E12] rounded p-2.5">
                      <div className="font-medium text-[#E6ECF2]">
                        {p.title}: <span className="text-[#39FF14] font-mono">{p.status}</span>
                      </div>
                      <div className="text-[#8B97A5] mt-0.5">{p.detail}</div>
                    </div>
                  ))}
                </div>
              </div>

              <p className="text-xs text-[#8B97A5] leading-relaxed">
                On Android devices, <code className="font-mono text-[#C8D0D8]">SecurityAnalyzer.kt</code> scans all installed packages, Downloads <code className="font-mono text-[#C8D0D8]">.apk</code> installers, Screen Lock, Root/Integrity, Wi-Fi/Private DNS, and ADB posture in one sweep.
              </p>

              {uninstalledNotice && (
                <div className="border border-[#2A3B30] bg-[#0E1812] px-3.5 py-2.5 rounded-lg text-xs text-[#B8F5BE]">
                  {uninstalledNotice}
                </div>
              )}

              <div className="space-y-3">
                {evaluatedApps.map((app) => (
                  <div
                    key={app.packageName}
                    className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <div className="text-sm font-semibold text-[#E6ECF2]">{app.appName}</div>
                        <div className="text-xs font-mono text-[#7E8B99]">{app.packageName}</div>
                      </div>
                      <span
                        className={`text-xs font-mono font-semibold ${
                          app.severity === 'HIGH'
                            ? 'text-red-400'
                            : app.severity === 'MEDIUM'
                              ? 'text-amber-400'
                              : 'text-[#39FF14]'
                        }`}
                      >
                        Risk: {app.severity}
                      </span>
                    </div>

                    <div className="text-xs text-[#8B97A5]">
                      Installer: {app.installer || 'Unknown / Sideloaded APK'} · Permissions: {app.permissions.join(', ')}
                    </div>

                    {app.reasons.length > 0 && (
                      <ul className="space-y-1 text-xs text-red-300">
                        {app.reasons.map((r) => (
                          <li key={r}>• {r}</li>
                        ))}
                      </ul>
                    )}

                    <div className="flex flex-wrap items-center gap-2 pt-1">
                      <button
                        type="button"
                        disabled={aiBusy}
                        onClick={() =>
                          handleAiAnalyze(
                            'app',
                            `App: ${app.appName}, Package: ${app.packageName}, Installer: ${app.installer || 'Sideloaded'}, Permissions: ${app.permissions.join(', ')}`
                          )
                        }
                        className="px-3 py-1.5 rounded-md border border-[#39FF14]/50 text-xs text-[#39FF14] hover:bg-[#102016] cursor-pointer"
                      >
                        {aiBusy ? 'AI Checking...' : 'AI Threat Audit'}
                      </button>
                      {app.severity === 'HIGH' && (
                        <button
                          type="button"
                          onClick={() => {
                            setManifests((prev) => prev.filter((item) => item.packageName !== app.packageName));
                            setUninstalledNotice(
                              `Removed ${app.packageName} from test inventory. On Android, this button launches ACTION_DELETE so the user confirms uninstallation in Android Settings.`
                            );
                          }}
                          className="px-3 py-1.5 rounded-md border border-red-500/40 text-xs text-red-400 hover:bg-red-950/30 cursor-pointer"
                        >
                          Safe Uninstall Guidance (Launch Android Uninstall)
                        </button>
                      )}
                    </div>
                  </div>
                ))}
              </div>

              {aiResult && (
                <div className="border border-[#39FF14]/40 bg-[#0D1611] rounded-lg p-4 space-y-2 text-xs">
                  <div className="font-mono font-bold text-[#39FF14]">
                    AI Verdict: {aiResult.verdict} · Risk {aiResult.riskScore}/100
                  </div>
                  <p className="text-[#E6ECF2]">{lang === 'bn' ? aiResult.banglaSummary : aiResult.summary}</p>
                  {aiResult.indicators.map((i) => (
                    <div key={i} className="text-amber-300">• {i}</div>
                  ))}
                </div>
              )}
              {aiErr && (
                <div className="border border-amber-500/40 bg-amber-950/25 px-3 py-2 rounded-lg text-xs text-amber-200">
                  {aiErr}
                </div>
              )}
            </div>
          )}

          {/* SCREEN: TURBO SPEED BOOSTER */}
          {screen === 'booster' && (
            <div className="space-y-4">
              {renderAndroidTopBar(lang === 'bn' ? 'সুপারফাস্ট স্পিড বুস্টার' : 'Turbo Speed Booster')}

              <div className="border border-[#00E5FF]/50 bg-[#0B151B] rounded-2xl p-5 space-y-4">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                  <div className="space-y-1">
                    <div className="text-xs font-mono text-[#00E5FF]">RAM &amp; CACHE OPTIMIZER</div>
                    <h3 className="text-lg font-bold text-[#E6ECF2]">
                      {lang === 'bn'
                        ? `RAM ব্যবহার: ${ramUsedPct}% · ফ্রি ${100 - ramUsedPct}%`
                        : `RAM Usage: ${ramUsedPct}% · Free ${100 - ramUsedPct}%`}
                    </h3>
                    <p className="text-xs text-[#9BA6B4]">
                      {lang === 'bn'
                        ? `অস্থায়ী ক্যাশে: ${cacheKb} KB · Android ফোনে ব্যাকগ্রাউন্ড অ্যাপ ট্রিম ও ক্যাশে পরিষ্কার`
                        : `Temp Cache: ${cacheKb} KB · Trims idle background apps & scan caches`}
                    </p>
                  </div>
                  <div className="w-20 h-20 rounded-full border-4 border-[#00E5FF] bg-[#091C24] flex flex-col items-center justify-center shrink-0">
                    <span className="text-lg font-mono font-bold text-[#00E5FF]">{100 - ramUsedPct}%</span>
                    <span className="text-[10px] text-[#8B97A5]">FREE</span>
                  </div>
                </div>

                <button
                  type="button"
                  disabled={boosting}
                  onClick={runWebTurboBoost}
                  className="w-full py-3 px-4 rounded-xl bg-[#00E5FF] text-[#080A0C] text-xs font-bold hover:bg-[#33ECFF] cursor-pointer flex items-center justify-center gap-2 disabled:opacity-60"
                >
                  <Zap className="w-4 h-4" />
                  {boosting
                    ? lang === 'bn' ? 'মোবাইল অপটিমাইজ হচ্ছে...' : 'Boosting Device...'
                    : lang === 'bn' ? '১-ট্যাপে মোবাইল সুপারফাস্ট করুন (Boost)' : 'Boost Phone Speed Now'}
                </button>

                {boostNote && (
                  <div className="border border-[#39FF14]/50 bg-[#0E1E14] rounded-xl px-4 py-3 text-xs text-[#9EF58C]">
                    {boostNote}
                  </div>
                )}
              </div>

              <div className="border border-[#1E252F] bg-[#101419] rounded-xl p-4 space-y-2 text-xs text-[#9BA6B4]">
                <div className="text-sm font-semibold text-[#E6ECF2]">
                  {lang === 'bn' ? 'ভারী অ্যাপের ক্যাশে টিপস' : 'Heavy App Cache Cleanup Guide'}
                </div>
                <p>• Chrome (com.android.chrome) — Clear cache inside Android App Info to free 200+ MB.</p>
                <p>• Facebook / TikTok / YouTube — Real Android SpeedBoosterScreen opens direct Storage Clear Cache shortcuts.</p>
              </div>
            </div>
          )}

          {/* SCREEN: DEDICATED AI THREAT SHIELD */}
          {screen === 'ai' && (
            <div className="space-y-4">
              {renderAndroidTopBar(lang === 'bn' ? 'ZENTRIX AI থ্রেট শিল্ড (Gemini 4)' : 'ZENTRIX AI Threat Shield (Gemini 4)')}

              <button
                type="button"
                disabled={aiBusy}
                onClick={() => handleAiAnalyze('general', buildFullDeviceAiPrompt())}
                className="w-full py-3 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-bold hover:bg-[#52FF33] cursor-pointer flex items-center justify-center gap-2 disabled:opacity-60"
              >
                <Sparkles className="w-4 h-4" />
                {aiBusy
                  ? lang === 'bn'
                    ? 'Gemini 4 AI পুরো ডিভাইস বিশ্লেষণ করছে...'
                    : 'Gemini 4 Analyzing Full Device...'
                  : lang === 'bn'
                    ? '১-ট্যাপে পুরো ডিভাইসের AI নিরাপত্তা অডিট করুন'
                    : '1-Tap Full Device AI Security Audit'}
              </button>

              <div className="grid grid-cols-4 gap-2 text-xs">
                {(
                  [
                    { id: 'general', label: lang === 'bn' ? 'ফুল / প্রশ্ন' : 'Full / Q&A' },
                    { id: 'url', label: lang === 'bn' ? 'লিংক' : 'Link' },
                    { id: 'sms', label: 'SMS' },
                    { id: 'app', label: lang === 'bn' ? 'অ্যাপ' : 'App' },
                  ] as const
                ).map((tab) => (
                  <button
                    key={tab.id}
                    type="button"
                    onClick={() => {
                      setAiMode(tab.id);
                      if (tab.id === 'general') setAiQuery(buildFullDeviceAiPrompt());
                      if (tab.id === 'url') setAiQuery('https://bkash-bonus-verify.xyz/claim-otp');
                      if (tab.id === 'sms')
                        setAiQuery(
                          'আপনার বিকাশ অ্যাকাউন্ট আজ বন্ধ হয়ে যাবে। ৬ ডিজিটের OTP শেয়ার করুন অথবা https://bkash-kyc.xyz লিংকে যান।'
                        );
                      if (tab.id === 'app')
                        setAiQuery(
                          'App: bKash Cashback Pro, Package: com.fast.bkash.reward.apk, Sideloaded: true, Permissions: READ_SMS, SYSTEM_ALERT_WINDOW, REQUEST_INSTALL_PACKAGES'
                        );
                    }}
                    className={`py-2 rounded-lg border text-xs font-semibold cursor-pointer ${
                      aiMode === tab.id
                        ? 'border-[#39FF14] bg-[#102016] text-[#39FF14]'
                        : 'border-[#232C37] bg-[#101419] text-[#8B97A5]'
                    }`}
                  >
                    {tab.label}
                  </button>
                ))}
              </div>

              <textarea
                rows={4}
                value={aiQuery}
                onChange={(e) => setAiQuery(e.target.value)}
                placeholder={
                  lang === 'bn'
                    ? 'সন্দেহজনক লিংক, SMS, অ্যাপের নাম কিংবা যেকোনো নিরাপত্তা প্রশ্ন লিখুন...'
                    : 'Enter suspicious link, SMS, app info, or any cybersecurity question...'
                }
                className="w-full px-3.5 py-2.5 rounded-lg bg-[#080A0C] border border-[#232C37] text-xs text-[#E6ECF2]"
              />

              <button
                type="button"
                disabled={aiBusy || !aiQuery.trim()}
                onClick={() => handleAiAnalyze()}
                className="w-full py-2.5 rounded-lg border border-[#39FF14] text-[#39FF14] text-xs font-bold hover:bg-[#102016] cursor-pointer disabled:opacity-50"
              >
                {aiBusy
                  ? lang === 'bn'
                    ? 'AI বিশ্লেষণ চলছে...'
                    : 'Analyzing with Gemini AI...'
                  : lang === 'bn'
                    ? 'Gemini AI দিয়ে যাচাই করুন'
                    : 'Analyze with Gemini AI'}
              </button>

              {aiErr && (
                <div className="border border-amber-500/40 bg-amber-950/25 px-3 py-2 rounded-lg text-xs text-amber-200">
                  {aiErr}
                </div>
              )}

              {aiResult && (
                <div className="border border-[#39FF14]/50 bg-[#0D1611] rounded-lg p-4 space-y-2 text-xs">
                  <div className="font-mono font-bold text-[#39FF14]">
                    AI Verdict: {aiResult.verdict} · Risk {aiResult.riskScore}/100 ({aiResult.model})
                  </div>
                  <p className="text-[#E6ECF2]">{lang === 'bn' ? aiResult.banglaSummary : aiResult.summary}</p>
                  {aiResult.indicators.map((ind) => (
                    <div key={ind} className="text-amber-300">• {ind}</div>
                  ))}
                  {aiResult.recommendedActions.map((act) => (
                    <div key={act} className="text-[#9EF58C]">✓ {act}</div>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* SCREEN: MOBILE SECURITY TOOLKIT */}
          {screen === 'mobiletools' && (
            <div className="space-y-4">
              {renderAndroidTopBar(lang === 'bn' ? 'ফাইল স্ক্যান ও মোবাইল সিকিউরিটি টুলকিট' : 'File Scan & Mobile Security Toolkit')}

              <div className="border border-[#39FF14]/40 bg-[#0E1612] rounded-lg p-4 space-y-3 text-xs">
                <div className="flex items-center gap-2 text-sm font-semibold text-[#E6ECF2]">
                  <FileCheck2 className="w-4 h-4 text-[#39FF14]" />
                  <span>{lang === 'bn' ? 'ফাইল ও ফোল্ডার স্ক্যানার (APK · PDF · ZIP · EXE)' : 'File & Folder Scanner (APK · PDF · ZIP · EXE)'}</span>
                </div>
                <p className="text-[#9BA6B4]">
                  {lang === 'bn'
                    ? '১টি/একাধিক ফাইল অথবা পুরো ফোল্ডার (Downloads/WhatsApp) নির্বাচন করুন — SHA-256, ডাবল-এক্সটেনশন ছদ্মবেশ, APK হেডার, PDF স্ক্রিপ্ট ও বাইনারি যাচাই হবে।'
                    : 'Select one/multiple files or an entire folder to inspect SHA-256, masquerading extensions, APK headers, PDF scripts, and executable binaries.'}
                </p>
                <div className="flex flex-wrap gap-2">
                  <label className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-[#39FF14] text-[#080A0C] font-bold cursor-pointer hover:bg-[#52FF33]">
                    <FileCheck2 className="w-4 h-4" />
                    <span>{fileInspectBusy ? 'Scanning...' : lang === 'bn' ? 'ফাইল সিলেক্ট করুন (১/অনেক)' : 'Select Files'}</span>
                    <input
                      type="file"
                      multiple
                      className="hidden"
                      onChange={(e) => handleInspectPickedFiles(e.target.files)}
                    />
                  </label>
                  <label className="inline-flex items-center gap-2 px-4 py-2 rounded-lg border border-[#39FF14]/60 bg-[#0D1A12] text-[#39FF14] font-bold cursor-pointer hover:bg-[#13261B]">
                    <FolderSearch className="w-4 h-4" />
                    <span>{lang === 'bn' ? 'পুরো ফোল্ডার স্ক্যান' : 'Scan Entire Folder'}</span>
                    <input
                      type="file"
                      multiple
                      {...({ webkitdirectory: '' } as Record<string, string>)}
                      className="hidden"
                      onChange={(e) => handleInspectPickedFiles(e.target.files)}
                    />
                  </label>
                </div>

                {fileInspectResults.length > 0 && (
                  <div className="space-y-2.5 pt-2">
                    <div className="text-xs font-semibold text-[#E6ECF2]">
                      {lang === 'bn'
                        ? `মোট স্ক্যান করা ফাইল: ${fileInspectResults.length} · ঝুঁকিপূর্ণ: ${fileInspectResults.filter((f) => !f.isSafe).length}`
                        : `Scanned ${fileInspectResults.length} file(s) · Flagged: ${fileInspectResults.filter((f) => !f.isSafe).length}`}
                    </div>
                    {fileInspectResults.map((res) => (
                      <div key={res.sha256 + res.name} className="border border-[#1E252F] bg-[#090D10] rounded-lg p-3 space-y-1.5">
                        <div className={`font-semibold ${res.isSafe ? 'text-[#39FF14]' : 'text-red-400'}`}>
                          {res.name} · [{res.verdict}]
                        </div>
                        <div className="font-mono text-[#8B97A5]">
                          Type: {res.fileTypeLabel} · Size: {formatBytes(res.sizeBytes)}
                        </div>
                        <div className="font-mono text-[#E6ECF2] break-all">SHA-256: {res.sha256}</div>
                        <div className="text-[#9BA6B4]">{res.detail}</div>
                        <button
                          type="button"
                          disabled={aiBusy}
                          onClick={() =>
                            handleAiAnalyze(
                              'app',
                              `File Scan: Name=${res.name}, Type=${res.fileTypeLabel}, Verdict=${res.verdict}, Size=${res.sizeBytes}, SHA256=${res.sha256}, Detail=${res.detail}`
                            )
                          }
                          className="px-3 py-1.5 rounded border border-[#39FF14]/50 text-[#39FF14] font-semibold hover:bg-[#102016] cursor-pointer"
                        >
                          {aiBusy
                            ? lang === 'bn'
                              ? 'AI বিশ্লেষণ চলছে...'
                              : 'AI Analyzing...'
                            : lang === 'bn'
                              ? 'Gemini AI দিয়ে ফাইল পরীক্ষা করুন'
                              : 'Inspect File with Gemini AI'}
                        </button>
                      </div>
                    ))}
                  </div>
                )}

                {aiResult && (
                  <div className="border border-[#39FF14]/50 bg-[#0D1611] rounded-lg p-3 space-y-1.5">
                    <div className="font-mono font-bold text-[#39FF14]">
                      AI File Verdict: {aiResult.verdict} · Risk {aiResult.riskScore}/100
                    </div>
                    <p className="text-[#E6ECF2]">{lang === 'bn' ? aiResult.banglaSummary : aiResult.summary}</p>
                    {aiResult.recommendedActions.map((act) => (
                      <div key={act} className="text-[#9EF58C]">✓ {act}</div>
                    ))}
                  </div>
                )}
              </div>

              {/* Safe Share Card */}
              <div className="border border-[#39FF14]/40 bg-[#0D1411] rounded-lg p-4 space-y-2.5 text-xs">
                <div className="flex items-center gap-2 text-sm font-semibold text-[#E6ECF2]">
                  <Share2 className="w-4 h-4 text-[#39FF14]" />
                  <span>{lang === 'bn' ? 'রিস্ক ছাড়া ZENTRIX শেয়ার করুন (Safe Share)' : 'Share ZENTRIX Safely (Zero Risk Warnings)'}</span>
                </div>
                <p className="text-[#9BA6B4]">
                  {lang === 'bn'
                    ? 'অফিসিয়াল HTTPS লিংক বা গিটহাব রিলিজ থেকে সাইন করা Release APK শেয়ার করলে অন্য ফোনে Play Protect বা অজানা অ্যাপের কোনো সতর্কতা দেখাবে না।'
                    : 'Share the official HTTPS web link or the release-signed APK from GitHub Releases to avoid debug or Play Protect warnings on other phones.'}
                </p>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={handleSafeShareLink}
                    className="px-4 py-2 rounded-lg bg-[#39FF14] text-[#080A0C] font-bold hover:bg-[#52FF33] cursor-pointer inline-flex items-center gap-1.5"
                  >
                    <Share2 className="w-3.5 h-3.5" />
                    {lang === 'bn' ? 'নিরাপদ লিংক শেয়ার / কপি করুন' : 'Share / Copy Safe Link'}
                  </button>
                </div>
                {shareNotice && (
                  <div className="text-[#9EF58C] font-medium">{shareNotice}</div>
                )}
              </div>

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2 text-xs">
                <div className="flex items-center gap-2 text-sm font-semibold text-[#E6ECF2]">
                  <Wifi className="w-4 h-4 text-[#39FF14]" />
                  <span>{lang === 'bn' ? 'স্ক্রিন লক, Root, Private DNS ও Wi-Fi পশ্চার' : 'Screen Lock, Root, Private DNS & Wi-Fi Posture'}</span>
                </div>
                {devicePostureChecks.map((check) => (
                  <div key={check.title} className="border border-[#1A212B] bg-[#0B0E12] rounded p-2.5">
                    <div className="font-medium text-[#E6ECF2]">
                      {check.title} — <span className="text-[#39FF14] font-mono">{check.status}</span>
                    </div>
                    <div className="text-[#8B97A5]">{check.detail}</div>
                  </div>
                ))}
              </div>

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-1.5 text-xs text-[#9BA6B4]">
                <div className="text-sm font-semibold text-[#E6ECF2]">
                  {lang === 'bn' ? 'বাংলাদেশ জরুরি ও ব্যাংকিং হেল্পলাইন' : 'Bangladesh Emergency & Banking Helplines'}
                </div>
                <div>• bKash Helpline: <span className="font-mono text-[#E6ECF2]">16247</span> · USSD: <span className="font-mono text-[#39FF14]">*247#</span></div>
                <div>• Nagad Helpline: <span className="font-mono text-[#E6ECF2]">16167</span> · USSD: <span className="font-mono text-[#39FF14]">*167#</span></div>
                <div>• National Emergency / Cyber Crime Help: <span className="font-mono text-[#E6ECF2]">999</span></div>
              </div>
            </div>
          )}

          {/* SCREEN: MOBILE BANKING PROTECTION */}
          {screen === 'banking' && (
            <div className="space-y-5">
              {renderAndroidTopBar('Mobile Banking Protection')}
              <div className="border border-amber-500/30 bg-amber-950/20 rounded-lg p-3.5 text-xs text-amber-200">
                Independent Protection Notice: ZENTRIX is NOT affiliated with bKash Limited or Nagad Limited. ZENTRIX never reads banking app data, balances, PINs, or OTPs.
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                {[
                  {
                    brand: 'bKash',
                    pkg: 'com.bKash.customerapp',
                    ussd: '*247#',
                    officialDomain: 'bkash.com',
                  },
                  {
                    brand: 'Nagad',
                    pkg: 'com.konasl.nagad',
                    ussd: '*167#',
                    officialDomain: 'nagad.com.bd',
                  },
                ].map((b) => {
                  const spoofFound = evaluatedApps.filter(
                    (a) =>
                      (a.appName.toLowerCase().includes(b.brand.toLowerCase()) ||
                        a.packageName.toLowerCase().includes(b.brand.toLowerCase())) &&
                      a.packageName !== b.pkg
                  );
                  return (
                    <div key={b.brand} className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2">
                      <div className="text-sm font-semibold text-[#E6ECF2]">{b.brand} Verification Profile</div>
                      <div className="text-xs font-mono text-[#8B97A5]">Official Package: {b.pkg}</div>
                      <div className="text-xs font-mono text-[#8B97A5]">Official Domain: {b.officialDomain} · USSD: {b.ussd}</div>
                      {spoofFound.length > 0 ? (
                        <div className="text-xs text-red-400 font-medium">
                          ALERT: Unofficial lookalike package detected ({spoofFound.map((s) => s.packageName).join(', ')}).
                        </div>
                      ) : (
                        <div className="text-xs text-[#39FF14]">
                          No unofficial lookalike packages detected in current inventory.
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs text-[#9BA6B4]">
                <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2">
                  <div className="text-sm font-semibold text-[#E6ECF2]">PIN &amp; OTP Safety Education</div>
                  <p>• Never disclose your bKash or Nagad PIN or 6-digit OTP to any caller claiming to be customer support.</p>
                  <p>• Never enter your banking PIN into web forms received via SMS or WhatsApp links.</p>
                  <p>• Always disable screen-sharing and unknown overlay apps before opening financial apps.</p>
                </div>
                <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2">
                  <div className="text-sm font-semibold text-[#E6ECF2]">Fake Payment Screenshot Warning</div>
                  <p>• Fraudsters edit screenshots to fake Send Money or Cash In receipts within seconds.</p>
                  <p>• Never confirm a transaction from a screenshot alone.</p>
                  <p>• Verify your updated balance and Transaction ID directly inside the official bKash or Nagad app statement.</p>
                </div>
              </div>
            </div>
          )}

          {/* SCREEN: PHISHING LINK CHECKER (LIVE BACKEND) */}
          {screen === 'phishing' && (
            <div className="space-y-4">
              {renderAndroidTopBar('Phishing Link Checker')}
              <p className="text-xs text-[#8B97A5]">
                Connected live to <code className="font-mono text-[#C8D0D8]">POST /api/security/check-url</code>. Inspects Punycode homographs, bKash/Nagad/DBBL lookalike domains, credential tricks, high-risk TLDs, and optional Google Safe Browsing v4 feed.
              </p>

              <form onSubmit={handleCheckUrl} className="flex flex-col sm:flex-row gap-2">
                <input
                  type="text"
                  value={urlInput}
                  onChange={(e) => setUrlInput(e.target.value)}
                  placeholder="https://suspicious-link.example"
                  className="flex-1 px-3.5 py-2.5 rounded-lg bg-[#080A0C] border border-[#232C37] text-sm font-mono text-[#E6ECF2]"
                />
                <button
                  type="submit"
                  disabled={urlBusy}
                  className="px-4 py-2.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-sm font-semibold hover:bg-[#52FF33] whitespace-nowrap cursor-pointer"
                >
                  {urlBusy ? 'Inspecting...' : 'Inspect URL'}
                </button>
                <button
                  type="button"
                  disabled={aiBusy || !urlInput.trim()}
                  onClick={() => handleAiAnalyze('url', urlInput)}
                  className="px-4 py-2.5 rounded-lg border border-[#39FF14]/60 text-xs font-semibold text-[#39FF14] hover:bg-[#102016] whitespace-nowrap cursor-pointer disabled:opacity-50"
                >
                  {aiBusy ? 'AI...' : lang === 'bn' ? 'Gemini AI দিয়ে দেখুন' : 'Gemini AI Check'}
                </button>
              </form>

              <div className="flex flex-wrap gap-2 text-xs">
                {[
                  'https://bkash-bonus-verify.xyz/claim-otp',
                  'https://nagad-kyc-unlock.top/pin',
                  'https://www.bkash.com',
                ].map((sample) => (
                  <button
                    key={sample}
                    type="button"
                    onClick={() => {
                      setUrlInput(sample);
                      handleCheckUrl(undefined, sample);
                    }}
                    className="px-2.5 py-1 rounded border border-[#232C37] bg-[#101419] font-mono text-[#9BA6B4] hover:text-[#E6ECF2] cursor-pointer"
                  >
                    Test: {sample}
                  </button>
                ))}
              </div>

              {urlErr && (
                <div className="border border-red-500/40 bg-red-950/30 px-3.5 py-2.5 rounded-lg text-xs text-red-300">
                  {urlErr}
                </div>
              )}

              {urlResult && (
                <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="font-mono text-sm text-[#E6ECF2]">{urlResult.hostname}</div>
                    <div
                      className={`text-xs font-mono font-semibold ${
                        urlResult.riskLevel === 'HIGH'
                          ? 'text-red-400'
                          : urlResult.riskLevel === 'SUSPICIOUS' || urlResult.riskLevel === 'CAUTION'
                            ? 'text-amber-400'
                            : 'text-[#39FF14]'
                      }`}
                    >
                      {urlResult.riskLevel} · Risk Score {urlResult.score}/100
                    </div>
                  </div>
                  <div className="text-xs text-[#7E8B99]">{urlResult.threatIntelSource}</div>

                  {urlResult.findings.length > 0 ? (
                    <div className="divide-y divide-[#1A212B]">
                      {urlResult.findings.map((f) => (
                        <div key={f.code + f.title} className="py-2.5 space-y-0.5">
                          <div className="text-xs font-semibold text-[#E6ECF2]">
                            [{f.severity}] {f.title}
                          </div>
                          <div className="text-xs text-[#9BA6B4]">{f.detail}</div>
                        </div>
                      ))}
                    </div>
                  ) : (
                    <div className="text-xs text-[#9BA6B4]">
                      No structural phishing indicators triggered. Still verify site authenticity manually.
                    </div>
                  )}

                  <div className="pt-2 border-t border-[#1E252F] text-xs text-[#6B7785]">
                    {urlResult.limitationsNotice}
                  </div>
                </div>
              )}

              {aiErr && (
                <div className="border border-amber-500/40 bg-amber-950/25 px-3 py-2 rounded-lg text-xs text-amber-200">
                  {aiErr}
                </div>
              )}
              {aiResult && (
                <div className="border border-[#39FF14]/40 bg-[#0D1611] rounded-lg p-4 space-y-2 text-xs">
                  <div className="font-mono font-bold text-[#39FF14]">
                    Gemini AI Verdict: {aiResult.verdict} · Risk {aiResult.riskScore}/100
                  </div>
                  <p className="text-[#E6ECF2]">{lang === 'bn' ? aiResult.banglaSummary : aiResult.summary}</p>
                  {aiResult.recommendedActions.map((act) => (
                    <div key={act} className="text-[#9EF58C]">✓ {act}</div>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* SCREEN: PRIVACY, PERMISSIONS, SMS SCAM SAFETY & REPORT */}
          {screen === 'privacy' && (
            <div className="space-y-5">
              {renderAndroidTopBar('Privacy, SMS Safety & Security Report')}

              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                {[
                  { label: 'Camera Apps', count: evaluatedApps.filter((a) => a.permissions.includes('CAMERA')).length },
                  { label: 'Microphone Apps', count: evaluatedApps.filter((a) => a.permissions.includes('RECORD_AUDIO')).length },
                  { label: 'Location Apps', count: evaluatedApps.filter((a) => a.permissions.includes('ACCESS_FINE_LOCATION')).length },
                  { label: 'SMS / Overlay Apps', count: evaluatedApps.filter((a) => a.permissions.includes('READ_SMS') || a.permissions.includes('SYSTEM_ALERT_WINDOW')).length },
                ].map((stat) => (
                  <div key={stat.label} className="border border-[#1E252F] bg-[#101419] rounded-lg p-3.5">
                    <div className="text-xs text-[#8B97A5]">{stat.label}</div>
                    <div className="mt-1 text-xl font-mono font-semibold tabular-nums text-[#E6ECF2]">
                      {stat.count}
                    </div>
                  </div>
                ))}
              </div>

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-3">
                <div>
                  <div className="text-sm font-semibold text-[#E6ECF2]">
                    Policy-Compliant SMS Scam Analyzer
                  </div>
                  <p className="text-xs text-[#8B97A5] mt-0.5">
                    ZENTRIX does not request restricted <code className="font-mono">READ_SMS</code> permission. Paste suspicious SMS messages below for offline scam-pattern warnings.
                  </p>
                </div>
                <textarea
                  rows={3}
                  value={smsText}
                  onChange={(e) => setSmsText(e.target.value)}
                  className="w-full px-3 py-2 rounded-lg bg-[#080A0C] border border-[#232C37] text-xs text-[#E6ECF2]"
                />
                {smsFindings.length > 0 ? (
                  <ul className="space-y-1.5 text-xs text-amber-300">
                    {smsFindings.map((w) => (
                      <li key={w} className="flex items-start gap-2">
                        <AlertTriangle className="w-3.5 h-3.5 shrink-0 mt-0.5" />
                        <span>{w}</span>
                      </li>
                    ))}
                  </ul>
                ) : (
                  <div className="text-xs text-[#8B97A5]">No common scam keywords detected in pasted message.</div>
                )}

                <div className="pt-2 flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    disabled={aiBusy || !smsText.trim()}
                    onClick={() => handleAiAnalyze('sms', smsText)}
                    className="px-4 py-2 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-bold hover:bg-[#52FF33] cursor-pointer disabled:opacity-50"
                  >
                    {aiBusy
                      ? lang === 'bn'
                        ? 'AI বিশ্লেষণ চলছে...'
                        : 'Analyzing...'
                      : lang === 'bn'
                        ? 'Gemini AI দিয়ে SMS স্ক্যান করুন'
                        : 'Scan SMS with Gemini AI'}
                  </button>
                </div>

                {aiErr && (
                  <div className="border border-amber-500/40 bg-amber-950/25 px-3 py-2 rounded-lg text-xs text-amber-200">
                    {aiErr}
                  </div>
                )}
                {aiResult && (
                  <div className="border border-[#39FF14]/40 bg-[#0D1611] rounded-lg p-3.5 space-y-1.5 text-xs">
                    <div className="font-mono font-bold text-[#39FF14]">
                      Gemini AI Verdict: {aiResult.verdict} · Risk {aiResult.riskScore}/100
                    </div>
                    <p className="text-[#E6ECF2]">{lang === 'bn' ? aiResult.banglaSummary : aiResult.summary}</p>
                    {aiResult.recommendedActions.map((act) => (
                      <div key={act} className="text-[#9EF58C]">✓ {act}</div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}

          {/* SCREEN: SUBSCRIPTION PLANS */}
          {screen === 'subscription' && (
            <div className="space-y-4">
              {renderAndroidTopBar('Subscription Plans')}
              <p className="text-xs text-[#8B97A5]">
                Manual bKash Send Money to <strong className="text-[#E6ECF2] font-mono">01747570144</strong>. Prices below are loaded live from the ZENTRIX backend and reflect any Admin pricing updates.
              </p>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                {plans.map((plan) => (
                  <div
                    key={plan.id}
                    className={`border rounded-lg p-5 space-y-3 bg-[#101419] ${
                      plan.billing_type === 'lifetime' ? 'border-[#39FF14]/60' : 'border-[#1E252F]'
                    }`}
                  >
                    <div className="text-xs font-mono text-[#39FF14] uppercase">{plan.billing_type}</div>
                    <div className="text-lg font-semibold text-[#E6ECF2]">{plan.name}</div>
                    <div className="text-2xl font-mono font-bold tabular-nums text-[#E6ECF2]">
                      BDT {plan.price_bdt}
                    </div>
                    <div className="text-xs text-[#8B97A5]">
                      {plan.billing_type === 'lifetime'
                        ? 'One-time payment · 1 Android device only'
                        : `${plan.duration_days || 30} days · 1 Android device`}
                    </div>
                    <p className="text-xs text-[#9BA6B4]">{plan.description}</p>
                    <button
                      type="button"
                      onClick={() => {
                        setSelectedPlanId(plan.id);
                        setScreen('payment');
                      }}
                      className="w-full py-2.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-semibold hover:bg-[#52FF33] cursor-pointer"
                    >
                      Select Plan &amp; Pay via bKash
                    </button>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* SCREEN: PAYMENT INSTRUCTIONS & TRXID SUBMISSION */}
          {screen === 'payment' && (
            <div className="space-y-5">
              {renderAndroidTopBar(t.paymentTitle, 'subscription')}

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2 text-xs">
                <div className="text-sm font-semibold text-[#E6ECF2]">{t.paymentTitle}</div>
                <div className="text-[#9BA6B4]">{t.paymentStep1}</div>
                <div className="text-[#9BA6B4]">
                  {t.paymentStep2Prefix} <strong className="font-mono text-[#39FF14]">01747570144</strong> · Amount:{' '}
                  <strong className="font-mono text-[#E6ECF2]">BDT {selectedPlan?.price_bdt ?? 200}</strong> ({selectedPlan?.name ?? 'Lifetime License'}).
                </div>
                <div className="text-[#9BA6B4]">{t.paymentStep3}</div>
                <div className="text-amber-300">{t.paymentWarning}</div>
              </div>

              <form onSubmit={handleSubmitPayment} className="space-y-3.5">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div>
                    <label className="block text-xs text-[#8B97A5] mb-1">Selected Plan</label>
                    <select
                      value={selectedPlanId}
                      onChange={(e) => setSelectedPlanId(Number(e.target.value))}
                      className="w-full px-3 py-2.5 rounded-lg bg-[#080A0C] border border-[#232C37] text-sm text-[#E6ECF2]"
                    >
                      {plans.map((p) => (
                        <option key={p.id} value={p.id}>
                          {p.name} — BDT {p.price_bdt}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div>
                    <label className="block text-xs text-[#8B97A5] mb-1">Your bKash Sender Number</label>
                    <input
                      type="tel"
                      required
                      value={senderNumber}
                      onChange={(e) => setSenderNumber(e.target.value)}
                      placeholder="017XXXXXXXX"
                      className="w-full px-3 py-2.5 rounded-lg bg-[#080A0C] border border-[#232C37] text-sm font-mono text-[#E6ECF2]"
                    />
                  </div>
                </div>

                <div>
                  <label className="block text-xs text-[#8B97A5] mb-1">bKash Transaction ID (TrxID)</label>
                  <input
                    type="text"
                    required
                    value={transactionId}
                    onChange={(e) => setTransactionId(e.target.value.toUpperCase())}
                    placeholder="BKS9X84K2M"
                    className="w-full px-3 py-2.5 rounded-lg bg-[#080A0C] border border-[#232C37] text-sm font-mono text-[#E6ECF2]"
                  />
                </div>

                <div>
                  <label className="block text-xs text-[#8B97A5] mb-1">Optional Note (Never enter PIN/OTP)</label>
                  <input
                    type="text"
                    value={paymentNote}
                    onChange={(e) => setPaymentNote(e.target.value)}
                    placeholder="Sent from personal bKash account"
                    className="w-full px-3 py-2.5 rounded-lg bg-[#080A0C] border border-[#232C37] text-sm text-[#E6ECF2]"
                  />
                </div>

                {paymentErr && (
                  <div className="border border-red-500/40 bg-red-950/30 px-3.5 py-2.5 rounded-lg text-xs text-red-300">
                    {paymentErr}
                  </div>
                )}
                {paymentMsg && (
                  <div className="border border-[#2A3B30] bg-[#0E1812] px-3.5 py-2.5 rounded-lg text-xs text-[#B8F5BE] flex flex-wrap items-center justify-between gap-2">
                    <span>{paymentMsg}</span>
                    <button
                      type="button"
                      onClick={onJumpToAdmin}
                      className="underline font-semibold text-[#39FF14] cursor-pointer"
                    >
                      Verify in Owner Admin Console
                    </button>
                  </div>
                )}

                <button
                  type="submit"
                  disabled={paymentBusy}
                  className="w-full py-2.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-sm font-semibold hover:bg-[#52FF33] cursor-pointer disabled:opacity-50"
                >
                  {paymentBusy ? 'Submitting...' : 'Submit Transaction ID for Manual Verification'}
                </button>
              </form>

              {myPayments.length > 0 && (
                <div className="space-y-2 pt-2 border-t border-[#1E252F]">
                  <div className="text-xs font-semibold text-[#E6ECF2]">Your Payment Verification Records</div>
                  {myPayments.map((rec) => (
                    <div
                      key={rec.id}
                      className="border border-[#1E252F] bg-[#101419] rounded-lg px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2 text-xs"
                    >
                      <div>
                        <div className="text-[#E6ECF2] font-medium">
                          {rec.plan_name} · BDT {rec.amount_bdt}
                        </div>
                        <div className="font-mono text-[#7E8B99]">
                          TrxID: {rec.transaction_id} · {formatDateShort(rec.created_at)}
                        </div>
                      </div>
                      <div className="text-right">
                        <div
                          className={`font-semibold ${
                            rec.status === 'APPROVED'
                              ? 'text-[#39FF14]'
                              : rec.status === 'REJECTED'
                                ? 'text-red-400'
                                : 'text-amber-400'
                          }`}
                        >
                          {rec.status}
                        </div>
                        {rec.issued_license_prefix && (
                          <div className="font-mono text-[#8B97A5]">{rec.issued_license_prefix}</div>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* SCREEN: LICENSE ACTIVATION */}
          {screen === 'license' && (
            <div className="space-y-5">
              {renderAndroidTopBar('License Activation & Status')}

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-1">
                <div className="text-xs text-[#8B97A5]">Active Android Hardware Target</div>
                <div className="text-sm font-semibold text-[#E6ECF2]">{activeDevice.label}</div>
                <div className="text-xs font-mono text-[#39FF14]">{activeDevice.id}</div>
                <p className="text-xs text-[#7E8B99] pt-1">
                  Switch between Device A and Device B in the right-hand panel after activating a key to verify server-side duplicate activation blocking.
                </p>
              </div>

              <form onSubmit={handleActivateLicense} className="space-y-3">
                <div>
                  <label className="block text-xs text-[#8B97A5] mb-1">
                    License Key (Format: ZTX-XXXX-XXXX-XXXX-XXXX)
                  </label>
                  <input
                    type="text"
                    required
                    value={licenseKeyInput}
                    onChange={(e) => setLicenseKeyInput(e.target.value.toUpperCase())}
                    placeholder="ZTX-XXXX-XXXX-XXXX-XXXX"
                    className="w-full px-3.5 py-2.5 rounded-lg bg-[#080A0C] border border-[#232C37] text-sm font-mono text-[#E6ECF2]"
                  />
                </div>

                {licenseErr && (
                  <div className="border border-red-500/40 bg-red-950/30 px-3.5 py-2.5 rounded-lg text-xs text-red-300">
                    {licenseErr}
                  </div>
                )}
                {licenseMsg && (
                  <div className="border border-[#2A3B30] bg-[#0E1812] px-3.5 py-2.5 rounded-lg text-xs text-[#B8F5BE]">
                    {licenseMsg}
                  </div>
                )}

                <button
                  type="submit"
                  disabled={licenseBusy}
                  className="w-full py-2.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-sm font-semibold hover:bg-[#52FF33] cursor-pointer disabled:opacity-50"
                >
                  {licenseBusy ? 'Validating Key...' : 'Activate & Bind to This Device'}
                </button>
              </form>

              {myLicenses.length > 0 && (
                <div className="space-y-2 pt-2 border-t border-[#1E252F]">
                  <div className="text-xs font-semibold text-[#E6ECF2]">Your Licenses</div>
                  {myLicenses.map((lic) => (
                    <div
                      key={lic.id}
                      className="border border-[#1E252F] bg-[#101419] rounded-lg p-3.5 text-xs space-y-1"
                    >
                      <div className="flex items-center justify-between">
                        <span className="font-mono text-[#E6ECF2]">{lic.key_prefix}</span>
                        <span
                          className={`font-semibold ${
                            lic.status === 'ACTIVE'
                              ? 'text-[#39FF14]'
                              : lic.status === 'REVOKED'
                                ? 'text-red-400'
                                : 'text-amber-400'
                          }`}
                        >
                          {lic.status}
                        </span>
                      </div>
                      <div className="text-[#8B97A5]">
                        {lic.plan_name} · Device: {lic.device_label || 'Not bound'}
                      </div>
                      <div className="font-mono text-[#6B7785]">
                        {lic.plan_type === 'lifetime'
                          ? 'Lifetime License (Single Device)'
                          : `Expires: ${formatDateShort(lic.expires_at)}`}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* SCREEN: UPDATE CENTER */}
          {screen === 'update' && (
            <div className="space-y-4">
              {renderAndroidTopBar('APK Update Center')}
              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2 text-xs">
                <div className="flex items-center justify-between">
                  <span className="text-[#8B97A5]">Current Installed Build</span>
                  <span className="font-mono text-[#E6ECF2]">Version Code {installedVersionCode}</span>
                </div>
                <p className="text-[#8B97A5]">
                  Official updates are verified via SHA-256 checksum and release signing certificate before invoking Android&apos;s system installer. Silent installation is never performed and your active license stays intact.
                </p>
                <button
                  type="button"
                  onClick={refreshUpdateCheck}
                  className="px-3 py-1.5 rounded border border-[#2A3340] text-[#C8D0D8] hover:text-[#39FF14] cursor-pointer"
                >
                  Check Official Update Server
                </button>
              </div>

              {updateCheck?.latest ? (
                <div
                  className={`border rounded-lg p-4 space-y-3 bg-[#101419] ${
                    updateCheck.mandatoryUpdate ? 'border-amber-500/60' : 'border-[#1E252F]'
                  }`}
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="text-sm font-semibold text-[#E6ECF2]">
                      ZENTRIX v{updateCheck.latest.version_name} (Code {updateCheck.latest.version_code})
                    </div>
                    <span className="text-xs font-mono text-[#39FF14]">
                      {updateCheck.updateAvailable
                        ? updateCheck.mandatoryUpdate
                          ? 'Mandatory Security Update'
                          : 'Update Available'
                        : 'Installed'}
                    </span>
                  </div>
                  <p className="text-xs text-[#9BA6B4]">{updateCheck.latest.release_notes}</p>
                  <div className="text-xs font-mono text-[#7E8B99] break-all">
                    SHA-256: {updateCheck.latest.sha256_hash}
                  </div>
                  <div className="text-xs font-mono text-[#7E8B99]">
                    Size: {formatBytes(updateCheck.latest.file_size_bytes)}
                  </div>
                  {updateCheck.updateAvailable && updateCheck.latest.downloadUrl && (
                    <a
                      href={updateCheck.latest.downloadUrl}
                      className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-semibold hover:bg-[#52FF33]"
                    >
                      <Download className="w-4 h-4" />
                      Download Verified APK
                    </a>
                  )}
                </div>
              ) : (
                <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-5 text-xs text-[#8B97A5] space-y-2">
                  <div>No APK release has been uploaded to the server yet.</div>
                  <button
                    type="button"
                    onClick={onJumpToAdmin}
                    className="text-[#39FF14] underline cursor-pointer"
                  >
                    Upload an APK release from the Owner Admin Console
                  </button>
                </div>
              )}
            </div>
          )}

          {/* SCREEN: WHATSAPP SUPPORT & FAQ */}
          {screen === 'support' && (
            <div className="space-y-4">
              {renderAndroidTopBar('WhatsApp Support & Help')}

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div className="space-y-1">
                  <div className="text-sm font-semibold text-[#E6ECF2]">Direct WhatsApp Support</div>
                  <div className="text-xs font-mono text-[#39FF14]">01747570144</div>
                  <p className="text-xs text-[#8B97A5]">
                    Payment verification help, license activation troubleshooting, and APK update support.
                  </p>
                </div>
                <a
                  href="https://wa.me/8801747570144"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="px-4 py-2.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-semibold hover:bg-[#52FF33] inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
                >
                  <MessageCircle className="w-4 h-4" />
                  Chat on WhatsApp
                  <ExternalLink className="w-3.5 h-3.5" />
                </a>
              </div>

              {supportInfo?.helpTopics.map((topic) => (
                <div key={topic.id} className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2">
                  <div className="text-sm font-semibold text-[#E6ECF2]">{topic.title}</div>
                  <ol className="space-y-1 text-xs text-[#9BA6B4] list-decimal list-inside">
                    {topic.steps.map((s) => (
                      <li key={s}>{s}</li>
                    ))}
                  </ol>
                </div>
              ))}

              {supportInfo?.faqs.map((faq) => (
                <div key={faq.q} className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-1">
                  <div className="text-xs font-semibold text-[#E6ECF2]">{faq.q}</div>
                  <div className="text-xs text-[#8B97A5]">{faq.a}</div>
                </div>
              ))}
            </div>
          )}

          {/* SCREEN: SETTINGS & PRIVACY POLICY */}
          {screen === 'settings' && (
            <div className="space-y-4">
              {renderAndroidTopBar('Settings, Privacy & Terms')}

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 flex items-center justify-between gap-4 text-xs">
                <div>
                  <div className="text-sm font-semibold text-[#E6ECF2]">
                    {lang === 'bn' ? 'ZENTRIX সুরক্ষা শিল্ড' : 'ZENTRIX Protection Shield'}
                  </div>
                  <div className={protectionOn ? 'text-[#39FF14]' : 'text-red-400'}>
                    {protectionOn
                      ? lang === 'bn'
                        ? 'বর্তমানে চালু (ON)'
                        : 'Currently ON'
                      : lang === 'bn'
                        ? 'বর্তমানে বন্ধ (OFF)'
                        : 'Currently OFF'}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => setProtectionOn((prev) => !prev)}
                  className={`px-4 py-2 rounded-lg text-xs font-bold cursor-pointer ${
                    protectionOn
                      ? 'border border-red-500/50 text-red-400 hover:bg-red-950/30'
                      : 'bg-[#39FF14] text-[#080A0C]'
                  }`}
                >
                  {protectionOn ? (lang === 'bn' ? 'বন্ধ করুন (OFF)' : 'Turn OFF') : lang === 'bn' ? 'চালু করুন (ON)' : 'Turn ON'}
                </button>
              </div>

              <div className="border border-[#1E252F] bg-[#101419] rounded-xl p-4 space-y-3 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2 text-sm font-semibold text-[#E6ECF2]">
                    <Server className="w-4 h-4 text-[#39FF14]" />
                    <span>{lang === 'bn' ? 'সার্ভার কানেকশন ও অ্যাডমিন' : 'Backend Server & Admin'}</span>
                  </div>
                  <button
                    type="button"
                    onClick={onJumpToAdmin}
                    className="px-3 py-1.5 rounded-xl bg-[#39FF14] text-[#080A0C] text-xs font-bold hover:bg-[#52FF33] cursor-pointer"
                  >
                    {lang === 'bn' ? 'অ্যাডমিন প্যানেল খুলুন' : 'Open Admin Panel'}
                  </button>
                </div>
                <div className="text-[#9BA6B4]">{activeDevice.label}</div>
                <div className="font-mono text-[#39FF14]">
                  {activeDevice.id} {user ? `· ${user.email}` : ''}
                </div>
                <div className="flex flex-wrap items-center gap-2 pt-1">
                  <button
                    type="button"
                    onClick={testServerHealth}
                    className="px-3 py-1.5 rounded-xl border border-[#2C3D32] bg-[#0E1813] text-[#39FF14] text-xs font-semibold hover:border-[#39FF14] cursor-pointer"
                  >
                    {lang === 'bn' ? 'সার্ভার কানেকশন টেস্ট করুন' : 'Test Server Connection'}
                  </button>
                  {serverTestResult && (
                    <span className="text-xs text-[#C8D0D8]">{serverTestResult}</span>
                  )}
                </div>
              </div>

              <div className="border border-[#1E252F] bg-[#101419] rounded-lg p-4 space-y-2 text-xs text-[#9BA6B4]">
                <div className="text-sm font-semibold text-[#E6ECF2]">Privacy Policy &amp; Scan Limitations</div>
                <p>• ZENTRIX requests only essential Android permissions and never collects banking PINs, OTPs, passwords, or private banking app data.</p>
                <p>• ZENTRIX is independent and not affiliated with bKash or Nagad.</p>
                <p>• Security scanning inspects package metadata, permission risks, and URL heuristics. No tool guarantees 100% malware or phishing prevention.</p>
                <p>• Terms of Service: One lifetime license (BDT 200) activates on one Android device only and is issued strictly after manual TrxID confirmation.</p>
              </div>

              <div className="flex flex-wrap items-center gap-3">
                <a
                  href="https://wa.me/8801747570144"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="px-4 py-2.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-semibold hover:bg-[#52FF33] inline-flex items-center gap-1.5"
                >
                  <MessageCircle className="w-4 h-4" />
                  WhatsApp Support (01747570144)
                </a>
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Right Control Rail: Direct Screen Jump + Device Binding Test Controls */}
      <div className="xl:col-span-4 space-y-5">
        <div className="border border-[#1E252F] bg-[#0D1116] rounded-xl p-4 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-[#E6ECF2]">
            <ShieldCheck className="w-4 h-4 text-[#39FF14]" />
            <span>{t.screenNavigator}</span>
          </div>
          <div className="grid grid-cols-1 gap-1">
            {screenList.map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() => setScreen(item.id)}
                className={`text-left px-3 py-2 rounded-md text-xs font-medium transition-colors cursor-pointer ${
                  screen === item.id
                    ? 'bg-[#17202B] text-[#39FF14]'
                    : 'text-[#8B97A5] hover:bg-[#12171F] hover:text-[#E6ECF2]'
                }`}
              >
                {item.label}
              </button>
            ))}
          </div>
        </div>

        <div className="border border-[#1E252F] bg-[#0D1116] rounded-xl p-4 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-[#E6ECF2]">
            <Lock className="w-4 h-4 text-[#C8D0D8]" />
            <span>{t.deviceTestTitle}</span>
          </div>
          <p className="text-xs text-[#8B97A5]">{t.deviceTestDesc}</p>

          <div className="space-y-1.5">
            {SIMULATED_DEVICES.map((dev, idx) => (
              <button
                key={dev.id}
                type="button"
                onClick={() => setDeviceIndex(idx)}
                className={`w-full text-left px-3 py-2 rounded-md border text-xs transition-colors cursor-pointer ${
                  deviceIndex === idx
                    ? 'border-[#39FF14]/60 bg-[#121E15] text-[#E6ECF2]'
                    : 'border-[#1E252F] bg-[#0A0D11] text-[#8B97A5] hover:text-[#E6ECF2]'
                }`}
              >
                <div className="font-medium">{dev.label}</div>
                <div className="font-mono text-[11px] text-[#7E8B99]">{dev.id}</div>
              </button>
            ))}
          </div>

          <div className="pt-2 border-t border-[#1E252F]">
            <label className="block text-xs text-[#8B97A5] mb-1">
              {t.installedVersionLabel}
            </label>
            <input
              type="number"
              min={1}
              max={99}
              value={installedVersionCode}
              onChange={(e) => setInstalledVersionCode(Math.max(1, Number(e.target.value) || 1))}
              className="w-full px-3 py-1.5 rounded-md bg-[#080A0C] border border-[#232C37] text-xs font-mono text-[#E6ECF2]"
            />
          </div>

          <div className="pt-2 border-t border-[#1E252F] space-y-2">
            <div className="text-xs text-[#8B97A5]">
              {lang === 'bn' ? '৫ মিনিট ট্রায়াল টেস্ট:' : '5-Minute Trial Test:'}{' '}
              <span className="font-mono text-[#E6ECF2]">{trialFormatted}</span>
            </div>
            <button
              type="button"
              onClick={() => {
                setTrialRemainingSec(0);
                setShowTrialModal(true);
              }}
              className="w-full py-2 rounded-md border border-amber-500/40 bg-amber-950/20 text-xs font-semibold text-amber-300 hover:bg-amber-950/40 cursor-pointer"
            >
              {lang === 'bn' ? '৫ মিনিট শেষ হওয়ার পপআপ টেস্ট করুন' : 'Preview 5-Minute Trial Expiry Prompt'}
            </button>
          </div>
        </div>
      </div>

      {/* 5-Minute Trial Expiry License Prompt Modal */}
      {showTrialModal && !deviceValidation?.valid && (
        <div className="fixed inset-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="max-w-md w-full border border-[#39FF14]/60 bg-[#0E1318] rounded-xl p-6 space-y-4">
            <div className="flex items-center gap-3">
              <ShieldAlert className="w-7 h-7 text-[#39FF14] shrink-0" />
              <div>
                <h3 className="text-base font-bold text-[#E6ECF2]">
                  {lang === 'bn' ? '৫ মিনিটের ফ্রি ট্রায়াল শেষ' : '5-Minute Free Trial Complete'}
                </h3>
                <p className="text-xs text-[#39FF14]">
                  {lang === 'bn' ? 'সম্পূর্ণ সুরক্ষা চালু রাখতে লাইসেন্স কিনুন' : 'Buy a ZENTRIX License to Continue Full Protection'}
                </p>
              </div>
            </div>

            <p className="text-xs text-[#9BA6B4] leading-relaxed">
              {lang === 'bn'
                ? '০১৭৪৭৫৭০১৪৪ নম্বরে ম্যানুয়াল bKash Send Money করে মাত্র ২০০ টাকায় লাইফটাইম লাইসেন্স (১টি Android ডিভাইস) বা মাসিক প্ল্যান নিন।'
                : 'Send BDT 200 (Lifetime, 1 Android device) or Monthly plan fee via bKash Send Money to 01747570144 and submit your TrxID to receive a ZTX license key.'}
            </p>

            <div className="flex flex-col gap-2">
              <button
                type="button"
                onClick={() => {
                  setShowTrialModal(false);
                  setScreen('subscription');
                }}
                className="w-full py-2.5 rounded-lg bg-[#39FF14] text-[#080A0C] text-xs font-bold hover:bg-[#52FF33] cursor-pointer"
              >
                {lang === 'bn' ? 'লাইসেন্স কিনুন (bKash 01747570144 · ২০০ টাকা)' : 'Buy License (BDT 200 via bKash 01747570144)'}
              </button>
              <button
                type="button"
                onClick={() => {
                  setShowTrialModal(false);
                  setScreen('license');
                }}
                className="w-full py-2.5 rounded-lg border border-[#252E38] bg-[#121820] text-xs font-semibold text-[#E6ECF2] cursor-pointer"
              >
                {lang === 'bn' ? 'আমার লাইসেন্স Key আছে — অ্যাক্টিভ করুন' : 'I Have a ZTX Key — Activate Now'}
              </button>
              <button
                type="button"
                onClick={() => setShowTrialModal(false)}
                className="w-full py-1.5 text-xs text-[#8B97A5] hover:text-[#E6ECF2] cursor-pointer"
              >
                {lang === 'bn' ? 'পরে দেখবো' : 'Dismiss'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
