"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useSyncExternalStore } from "react";
import { BookOpen, Cpu, CreditCard, FileText, LayoutDashboard, LogOut, PlusCircle, Repeat, ShieldCheck } from "lucide-react";
import { clearAdminSession, getAdminToken, getAdminUser } from "@/lib/auth";

const emptySubscribe = () => () => {};

export function AdminShell({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const token = useSyncExternalStore(emptySubscribe, getAdminToken, () => null);
  const hydrated = useSyncExternalStore(emptySubscribe, () => true, () => false);
  const user = hydrated && token ? getAdminUser() : null;

  useEffect(() => {
    if (hydrated && !token) {
      router.replace("/login");
    }
  }, [hydrated, token, router]);

  useEffect(() => {
    const onUnauthorized = () => router.replace("/login");
    window.addEventListener("smartcard:unauthorized", onUnauthorized);
    return () => window.removeEventListener("smartcard:unauthorized", onUnauthorized);
  }, [router]);

  const handleLogout = () => {
    clearAdminSession();
    router.replace("/login");
  };

  if (!hydrated || !token) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-slate-50 text-slate-600 text-sm">
        Đang kiểm tra phiên đăng nhập...
      </div>
    );
  }

  const navItems = [
    { href: "/", label: "Dashboard Thẻ", icon: LayoutDashboard, active: pathname === "/" },
    { href: "/cards/new", label: "Phát hành thẻ", icon: PlusCircle, active: pathname === "/cards/new" },
    { href: "/books", label: "Quản lý Sách", icon: BookOpen, active: pathname === "/books" },
    { href: "/loans", label: "Mượn / Trả", icon: Repeat, active: pathname === "/loans" },
    { href: "/terminal", label: "Demo Thẻ Ảo", icon: Cpu, active: pathname === "/terminal" },
    { href: "/audit-logs", label: "Audit Logs", icon: FileText, active: pathname === "/audit-logs" },
  ];

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900 flex flex-col">
      <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/95 backdrop-blur">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 h-16 flex items-center justify-between gap-4">
          <div className="flex items-center gap-6">
            <Link href="/" className="flex items-center gap-2.5 font-semibold text-slate-900">
              <span className="inline-flex h-9 w-9 items-center justify-center rounded-lg bg-teal-700 text-white shadow-sm">
                <CreditCard className="h-5 w-5" />
              </span>
              <div className="leading-tight">
                <div className="text-sm font-bold tracking-tight">SmartCard Library</div>
                <div className="text-[11px] font-medium text-slate-500">Admin Portal</div>
              </div>
            </Link>

            <nav className="hidden md:flex items-center gap-1">
              {navItems.map((item) => {
                const Icon = item.icon;
                return (
                  <Link
                    key={item.href}
                    href={item.href}
                    className={`inline-flex items-center gap-2 rounded-lg px-3 py-2 text-sm font-medium transition-colors ${
                      item.active
                        ? "bg-teal-50 text-teal-800"
                        : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
                    }`}
                  >
                    <Icon className="h-4 w-4" />
                    {item.label}
                  </Link>
                );
              })}
            </nav>
          </div>

          <div className="flex items-center gap-3">
            <div className="hidden sm:flex items-center gap-2 rounded-lg bg-slate-100 px-3 py-1.5 text-xs text-slate-700">
              <ShieldCheck className="h-4 w-4 text-teal-700" />
              <span className="font-semibold">{user?.fullName || user?.username || "Admin"}</span>
              <span className="text-slate-400">|</span>
              <span className="text-slate-500">{user?.username}</span>
            </div>
            <button
              type="button"
              onClick={handleLogout}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-sm font-medium text-slate-700 hover:bg-rose-50 hover:text-rose-700 hover:border-rose-200 transition-colors cursor-pointer"
            >
              <LogOut className="h-4 w-4" />
              <span className="hidden sm:inline">Đăng xuất</span>
            </button>
          </div>
        </div>

        <nav className="md:hidden border-t border-slate-100 px-4 py-2 flex items-center gap-2 overflow-x-auto">
          {navItems.map((item) => {
            const Icon = item.icon;
            return (
              <Link
                key={item.href}
                href={item.href}
                className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium whitespace-nowrap ${
                  item.active ? "bg-teal-50 text-teal-800" : "text-slate-600 hover:bg-slate-100"
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                {item.label}
              </Link>
            );
          })}
        </nav>
      </header>

      <main className="flex-1 mx-auto w-full max-w-7xl px-4 sm:px-6 lg:px-8 py-6">{children}</main>
    </div>
  );
}
