import { useEffect, useState } from 'react';
import {
  Code2,
  Menu,
  MessageCircle,
  Shield,
  Smartphone,
  X,
} from 'lucide-react';
import { AdminConsole } from './components/AdminConsole';
import { AndroidClientWorkspace } from './components/AndroidClientWorkspace';
import { SourceExplorer } from './components/SourceExplorer';
import { ZentrixEmblem } from './components/ZentrixEmblem';
import { UI_TEXT } from './i18n';
import type { AppLang } from './i18n';

type WorkspaceSection = 'android-client' | 'owner-admin' | 'source-explorer';

function resolveSectionFromLocation(): WorkspaceSection {
  if (typeof window === 'undefined') return 'android-client';
  const path = window.location.pathname.toLowerCase();
  const hash = window.location.hash.toLowerCase();
  if (path.startsWith('/admin') || path.startsWith('/owner') || hash.includes('admin')) {
    return 'owner-admin';
  }
  if (path.startsWith('/source') || hash.includes('source')) {
    return 'source-explorer';
  }
  return 'android-client';
}

export default function App() {
  const [section, setSection] = useState<WorkspaceSection>(() => resolveSectionFromLocation());
  const [lang, setLang] = useState<AppLang>('bn');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  // Admin session held strictly in React state memory (never localStorage)
  const [adminToken, setAdminToken] = useState<string | null>(null);
  const [adminEmail, setAdminEmail] = useState<string | null>(null);

  // Seamless handoff of a newly approved license key from Admin Console -> Android Client
  const [handedOffKey, setHandedOffKey] = useState<string | null>(null);

  const t = UI_TEXT[lang];

  useEffect(() => {
    const onPopState = () => {
      const next = resolveSectionFromLocation();
      if (next === 'source-explorer' && !adminToken) {
        setSection('owner-admin');
      } else {
        setSection(next);
      }
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, [adminToken]);

  // If user opened /source without admin token, route to admin login gate cleanly
  useEffect(() => {
    if (section === 'source-explorer' && !adminToken) {
      setSection('owner-admin');
    }
  }, [section, adminToken]);

  const navItems: Array<{
    id: WorkspaceSection;
    label: string;
    shortLabel: string;
    detail: string;
    icon: typeof Smartphone;
  }> = [
    {
      id: 'android-client',
      label: t.navAndroid,
      shortLabel: lang === 'bn' ? 'অ্যাপ' : 'App',
      detail: t.navAndroidDetail,
      icon: Smartphone,
    },
    {
      id: 'owner-admin',
      label: t.navAdmin,
      shortLabel: lang === 'bn' ? 'অ্যাডমিন প্যানেল' : 'Admin Panel',
      detail: t.navAdminDetail,
      icon: Shield,
    },
    ...(adminToken
      ? [
          {
            id: 'source-explorer' as const,
            label: t.navSource,
            shortLabel: lang === 'bn' ? 'সোর্স কোড' : 'Source',
            detail: t.navSourceDetail,
            icon: Code2,
          },
        ]
      : []),
  ];

  const currentBreadcrumb =
    section === 'android-client'
      ? t.navAndroid
      : section === 'owner-admin'
        ? t.navAdmin
        : t.navSource;

  const handleSelectSection = (target: WorkspaceSection) => {
    setSection(target);
    setMobileMenuOpen(false);
    const nextPath = target === 'owner-admin' ? '/admin' : target === 'source-explorer' ? '/source' : '/';
    if (window.location.pathname !== nextPath) {
      window.history.replaceState(null, '', nextPath);
    }
  };

  return (
    <div className="min-h-screen bg-[#080A0C] text-[#E6ECF2] flex">
      {/* Persistent Desktop Sidebar */}
      <aside className="hidden lg:flex lg:flex-col lg:w-64 lg:shrink-0 border-r border-[#1A2029] bg-[#0B0E12]">
        <div className="px-5 py-5 border-b border-[#1A2029] flex items-center gap-3">
          <ZentrixEmblem size={38} />
          <div className="min-w-0">
            <div className="font-display text-lg font-bold tracking-wider text-[#E6ECF2] leading-tight">
              ZENTRIX
            </div>
            <div className="text-[11px] text-[#39FF14] truncate">{t.tagline}</div>
          </div>
        </div>

        <nav className="flex-1 p-3 space-y-1.5">
          {navItems.map((item) => {
            const Icon = item.icon;
            const active = section === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => handleSelectSection(item.id)}
                className={`w-full text-left px-3.5 py-3 rounded-xl transition-all flex items-start gap-3 cursor-pointer ${
                  active
                    ? 'bg-[#141E22] text-[#E6ECF2] border border-[#39FF14]/40'
                    : 'text-[#8B97A5] hover:bg-[#10141A] hover:text-[#E6ECF2] border border-transparent'
                }`}
              >
                <Icon
                  className={`w-4 h-4 mt-0.5 shrink-0 ${
                    active ? 'text-[#39FF14]' : 'text-[#6B7785]'
                  }`}
                />
                <div className="min-w-0">
                  <div className="text-sm font-medium leading-tight">{item.label}</div>
                  <div className="text-xs text-[#6B7785] mt-0.5">{item.detail}</div>
                </div>
              </button>
            );
          })}
        </nav>

        <div className="px-4 py-3 border-t border-[#1A2029] space-y-2">
          <div className="text-[11px] text-[#7E8B99]">{t.languageLabel}</div>
          <div className="flex items-center gap-1 p-1 bg-[#101419] border border-[#1E252F] rounded-xl">
            <button
              type="button"
              onClick={() => setLang('bn')}
              className={`flex-1 py-1.5 text-xs font-semibold rounded-lg cursor-pointer ${
                lang === 'bn' ? 'bg-[#1D2530] text-[#39FF14]' : 'text-[#8B97A5] hover:text-[#E6ECF2]'
              }`}
            >
              বাংলা
            </button>
            <button
              type="button"
              onClick={() => setLang('en')}
              className={`flex-1 py-1.5 text-xs font-semibold rounded-lg cursor-pointer ${
                lang === 'en' ? 'bg-[#1D2530] text-[#39FF14]' : 'text-[#8B97A5] hover:text-[#E6ECF2]'
              }`}
            >
              English
            </button>
          </div>
        </div>

        <div className="p-4 border-t border-[#1A2029] space-y-2 text-xs text-[#7E8B99]">
          <div className="font-medium text-[#C8D0D8]">{t.officialSupportHeader}</div>
          <div className="font-mono text-[#39FF14]">01747570144</div>
          <div>{t.lifetimeSummary}</div>
          <div className="pt-1 text-[11px] text-[#5F6C7B]">{t.independentNotice}</div>
        </div>
      </aside>

      {/* Mobile Drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 lg:hidden flex">
          <div className="w-72 max-w-[85vw] bg-[#0B0E12] border-r border-[#1A2029] flex flex-col">
            <div className="px-5 py-4 border-b border-[#1A2029] flex items-center justify-between">
              <div className="flex items-center gap-2.5">
                <ZentrixEmblem size={32} />
                <span className="font-display font-bold tracking-wider text-[#E6ECF2]">ZENTRIX</span>
              </div>
              <button
                type="button"
                onClick={() => setMobileMenuOpen(false)}
                className="p-1.5 text-[#8B97A5] hover:text-[#E6ECF2] cursor-pointer"
                aria-label="Close navigation menu"
              >
                <X className="w-5 h-5" />
              </button>
            </div>
            <nav className="p-3 space-y-1.5 flex-1">
              {navItems.map((item) => {
                const Icon = item.icon;
                const active = section === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => handleSelectSection(item.id)}
                    className={`w-full text-left px-3.5 py-3 rounded-xl flex items-center gap-3 cursor-pointer ${
                      active ? 'bg-[#141E22] text-[#39FF14] border border-[#39FF14]/40' : 'text-[#9BA6B4]'
                    }`}
                  >
                    <Icon className="w-4 h-4 shrink-0" />
                    <span className="text-sm font-medium">{item.label}</span>
                  </button>
                );
              })}
            </nav>
            <div className="p-4 border-t border-[#1A2029]">
              <div className="flex items-center gap-1 p-1 bg-[#101419] border border-[#1E252F] rounded-xl">
                <button
                  type="button"
                  onClick={() => setLang('bn')}
                  className={`flex-1 py-1.5 text-xs font-medium rounded-lg cursor-pointer ${
                    lang === 'bn' ? 'bg-[#1D2530] text-[#39FF14]' : 'text-[#8B97A5]'
                  }`}
                >
                  বাংলা
                </button>
                <button
                  type="button"
                  onClick={() => setLang('en')}
                  className={`flex-1 py-1.5 text-xs font-medium rounded-lg cursor-pointer ${
                    lang === 'en' ? 'bg-[#1D2530] text-[#39FF14]' : 'text-[#8B97A5]'
                  }`}
                >
                  English
                </button>
              </div>
            </div>
          </div>
          <div
            className="flex-1 bg-black/70"
            onClick={() => setMobileMenuOpen(false)}
            aria-hidden="true"
          />
        </div>
      )}

      {/* Main Content Area */}
      <div className="flex-1 min-w-0 flex flex-col">
        {/* Top Bar with always-accessible Admin Panel switcher */}
        <header className="px-4 lg:px-8 py-2.5 border-b border-[#1A2029] bg-[#0B0E12] flex flex-wrap items-center justify-between gap-3 shrink-0">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              className="lg:hidden p-1.5 -ml-1.5 text-[#9BA6B4] hover:text-[#E6ECF2] cursor-pointer"
              aria-label="Open navigation menu"
            >
              <Menu className="w-5 h-5" />
            </button>
            <div className="flex items-center gap-2 text-sm truncate">
              <span className="font-display font-semibold text-[#E6ECF2] whitespace-nowrap">ZENTRIX</span>
              <span className="text-[#4B5664]" aria-hidden="true">/</span>
              <span className="text-[#9BA6B4] truncate">{currentBreadcrumb}</span>
            </div>
          </div>

          <div className="flex items-center gap-2 flex-wrap">
            {/* Always-visible workspace switcher across mobile & desktop */}
            <div className="flex items-center gap-1 p-1 bg-[#101419] border border-[#1E252F] rounded-xl">
              {navItems.map((item) => {
                const Icon = item.icon;
                const active = section === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => handleSelectSection(item.id)}
                    className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-all flex items-center gap-1.5 whitespace-nowrap cursor-pointer ${
                      active
                        ? 'bg-[#39FF14] text-[#080A0C]'
                        : 'text-[#9BA6B4] hover:text-[#E6ECF2]'
                    }`}
                  >
                    <Icon className="w-3.5 h-3.5 shrink-0" />
                    <span>{item.shortLabel}</span>
                  </button>
                );
              })}
            </div>

            <a
              href="https://wa.me/8801747570144"
              target="_blank"
              rel="noopener noreferrer"
              className="px-3.5 py-2 rounded-xl border border-[#2A3B30] bg-[#101A13] text-[#39FF14] text-xs font-semibold hover:bg-[#15241A] transition-colors flex items-center gap-1.5 whitespace-nowrap shrink-0"
            >
              <MessageCircle className="w-3.5 h-3.5" />
              <span className="hidden sm:inline">{t.whatsappSupport}</span>
            </a>
          </div>
        </header>

        <main className="flex-1 p-4 sm:p-5 lg:p-8 max-w-[1440px] w-full mx-auto">
          {section === 'android-client' && (
            <AndroidClientWorkspace
              lang={lang}
              handedOffKey={handedOffKey}
              onClearHandedOffKey={() => setHandedOffKey(null)}
              onJumpToAdmin={() => handleSelectSection('owner-admin')}
            />
          )}

          {section === 'owner-admin' && (
            <AdminConsole
              lang={lang}
              adminToken={adminToken}
              adminEmail={adminEmail}
              onAdminAuthenticated={(tok, mail) => {
                setAdminToken(tok);
                setAdminEmail(mail);
              }}
              onAdminLogout={() => {
                setAdminToken(null);
                setAdminEmail(null);
                handleSelectSection('android-client');
              }}
              onHandoffLicenseKey={(key) => {
                setHandedOffKey(key);
                handleSelectSection('android-client');
              }}
            />
          )}

          {section === 'source-explorer' && adminToken && <SourceExplorer adminToken={adminToken} />}
        </main>
      </div>
    </div>
  );
}
