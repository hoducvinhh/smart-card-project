"use client";

import { useSearchParams } from "next/navigation";
import { Suspense, useCallback, useEffect, useState } from "react";
import {
  BookOpen,
  CheckCircle2,
  Cpu,
  CreditCard,
  KeyRound,
  LockOpen,
  RefreshCw,
  Repeat,
  ShieldCheck,
  Terminal,
  UserCheck,
} from "lucide-react";
import { AdminShell } from "@/components/AdminShell";
import { BorrowStatusBadge, CardStatusBadge, FineStatusBadge } from "@/components/StatusBadge";
import { adminApi, ApiClientError, cardTerminalApi } from "@/lib/api";
import type {
  AdminCardSummaryResponse,
  BookResponse,
  BorrowRecordResponse,
  CardPublicKeyResponse,
  CardStatusResponse,
  LoanChallengeResponse,
  SimulatorStatusResponse,
  VerifyPinResponse,
} from "@/lib/types";

interface ApduTraceEntry {
  id: string;
  time: string;
  title: string;
  status: "OK" | "ERROR";
  details: string[];
  cmdHex?: string;
  respHex?: string;
  payload?: string;
  signatureB64?: string;
}

type TerminalTab = "issue" | "profile" | "pin" | "loans";

function TerminalContent() {
  const searchParams = useSearchParams();
  const [activeTab, setActiveTab] = useState<TerminalTab>("profile");
  const [selectedUid, setSelectedUid] = useState(() => searchParams.get("cardUid") ?? "");

  const [cardsList, setCardsList] = useState<AdminCardSummaryResponse[]>([]);
  const [booksList, setBooksList] = useState<BookResponse[]>([]);

  const [cardStatus, setCardStatus] = useState<CardStatusResponse | null>(null);
  const [simStatus, setSimStatus] = useState<SimulatorStatusResponse | null>(null);
  const [publicKeyInfo, setPublicKeyInfo] = useState<CardPublicKeyResponse | null>(null);
  const [cardLoans, setCardLoans] = useState<BorrowRecordResponse[]>([]);
  const [verifiedSession, setVerifiedSession] = useState<VerifyPinResponse | null>(null);

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [traces, setTraces] = useState<ApduTraceEntry[]>([]);

  // Tab 1: Issue Card
  const [newCardUid, setNewCardUid] = useState("CARD-DEMO-001");
  const [newCardPin, setNewCardPin] = useState("123456");
  const [newReaderCode, setNewReaderCode] = useState("RD-DEMO-01");
  const [newFullName, setNewFullName] = useState("Nguyễn Minh Khôi");
  const [newDob, setNewDob] = useState("2003-08-20");
  const [newStudentId, setNewStudentId] = useState("SV20240088");
  const [newEmail, setNewEmail] = useState("khoi.nm@university.edu.vn");

  // Tab 2: Verify & Edit Profile
  const [verifyPinInput, setVerifyPinInput] = useState("");
  const [editFullName, setEditFullName] = useState("");
  const [editDob, setEditDob] = useState("");
  const [editStudentId, setEditStudentId] = useState("");
  const [editEmail, setEditEmail] = useState("");

  // Tab 3: Change PIN
  const [oldPinInput, setOldPinInput] = useState("");
  const [newPinInput, setNewPinInput] = useState("");

  // Tab 4: Loans + RSA
  const [selectedBookCode, setSelectedBookCode] = useState("");
  const [loanPinInput, setLoanPinInput] = useState("");
  const [activeChallenge, setActiveChallenge] = useState<LoanChallengeResponse | null>(null);

  const pushTrace = useCallback((entry: Omit<ApduTraceEntry, "id" | "time">) => {
    setTraces((prev) => [
      {
        ...entry,
        id: `${Date.now()}-${Math.random().toString(16).slice(2)}`,
        time: new Date().toLocaleTimeString("vi-VN"),
      },
      ...prev.slice(0, 19),
    ]);
  }, []);

  const loadBootstrap = useCallback(async () => {
    const [cardsRes, booksRes] = await Promise.all([
      adminApi.listCards({ includeDeleted: false, page: 0, size: 50 }),
      adminApi.listBooks({ page: 0, size: 50 }),
    ]);
    return { cardsRes, booksRes };
  }, []);

  useEffect(() => {
    let cancelled = false;
    loadBootstrap()
      .then(({ cardsRes, booksRes }) => {
        if (cancelled) return;
        setCardsList(cardsRes.items);
        setBooksList(booksRes.items);
        if (!selectedUid && cardsRes.items.length > 0) {
          setSelectedUid(cardsRes.items[0].cardUid);
        }
        const availBook = booksRes.items.find((b) => b.status === "AVAILABLE" && b.availableQuantity > 0);
        if (availBook) {
          setSelectedBookCode(availBook.bookCode);
        }
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [loadBootstrap, selectedUid]);

  const inspectSelectedCard = useCallback(
    async (uidOverride?: string) => {
      const uid = (uidOverride ?? selectedUid).trim();
      if (!uid) return;
      setError(null);
      try {
        const [st, sim, pub, loans] = await Promise.all([
          cardTerminalApi.getCardStatus(uid),
          adminApi.getSimulatorStatus(uid),
          cardTerminalApi.getPublicKey(uid),
          cardTerminalApi.getCardLoans(uid),
        ]);
        setCardStatus(st);
        setSimStatus(sim);
        setPublicKeyInfo(pub);
        setCardLoans(loans);
        pushTrace({
          title: `GET_STATUS (${uid})`,
          status: "OK",
          details: [
            `Applet AID: ${sim.appletAid}`,
            `Status: ${st.status} | PIN Tries Remaining: ${sim.triesRemaining}`,
            `RSA-2048 Key Fingerprint: ${pub.fingerprint || "N/A"}`,
          ],
          cmdHex: sim.requestApduHex,
          respHex: sim.responseApduHex,
        });
      } catch (err) {
        const msg = err instanceof ApiClientError ? err.message : "Không thể kiểm tra thẻ ảo.";
        setError(msg);
        pushTrace({
          title: `GET_STATUS (${uid})`,
          status: "ERROR",
          details: [msg],
        });
      }
    },
    [selectedUid, pushTrace]
  );

  // 1. Issue Card
  const handleIssueCard = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const created = await adminApi.createCard({
        cardUid: newCardUid.trim(),
        pin: newCardPin.trim(),
        readerCode: newReaderCode.trim(),
        fullName: newFullName.trim(),
        dateOfBirth: newDob,
        studentId: newStudentId.trim(),
        email: newEmail.trim(),
      });
      setSelectedUid(created.cardUid);
      setVerifiedSession(null);
      const { cardsRes } = await loadBootstrap();
      setCardsList(cardsRes.items);
      await inspectSelectedCard(created.cardUid);
      setNotice(`Đã cấp thẻ ${created.cardUid}, cài LibraryCardApplet & sinh cặp khóa RSA-2048 trên thẻ ảo!`);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Cấp thẻ thất bại.");
    } finally {
      setBusy(false);
    }
  };

  // 2. Verify PIN & Load EEPROM Profile
  const handleVerifyPin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedUid.trim()) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await cardTerminalApi.verifyPin(selectedUid.trim(), verifyPinInput.trim());
      setVerifiedSession(res);
      setEditFullName(res.profile.fullName);
      setEditDob(res.profile.dateOfBirth);
      setEditStudentId(res.profile.studentId);
      setEditEmail(res.profile.email);
      await inspectSelectedCard(selectedUid.trim());
      setNotice("Xác thực PIN thành công trên jCardSim và đã giải mã hồ sơ từ EEPROM!");
      pushTrace({
        title: `VERIFY_PIN + READ_EEPROM (${selectedUid})`,
        status: "OK",
        details: [
          "SW=9000 | Đọc thành công hồ sơ JSON mã hóa AES-128 trên EEPROM thẻ ảo",
          `Chủ thẻ: ${res.profile.fullName} (${res.profile.readerCode})`,
        ],
      });
    } catch (err) {
      const msg = err instanceof ApiClientError ? err.message : "Xác thực PIN thất bại.";
      setError(msg);
      pushTrace({
        title: `VERIFY_PIN (${selectedUid})`,
        status: "ERROR",
        details: [msg],
      });
      await inspectSelectedCard(selectedUid.trim());
    } finally {
      setBusy(false);
    }
  };

  // 2b. Update Profile on Virtual Card EEPROM
  const handleUpdateProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedUid.trim()) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const updated = await cardTerminalApi.updateProfile(selectedUid.trim(), {
        pin: verifyPinInput.trim(),
        fullName: editFullName.trim(),
        dateOfBirth: editDob,
        studentId: editStudentId.trim(),
        email: editEmail.trim(),
        removeAvatar: false,
      });
      setVerifiedSession(updated);
      setNotice("Đã ghi hồ sơ mới (mã hóa AES-128) vào EEPROM thẻ ảo jCardSim!");
      pushTrace({
        title: `WRITE_EEPROM (${selectedUid})`,
        status: "OK",
        details: [`Cập nhật thành công: ${updated.profile.fullName} | ${updated.profile.email}`],
      });
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Cập nhật hồ sơ thất bại.");
    } finally {
      setBusy(false);
    }
  };

  // 3. Change PIN
  const handleChangePin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedUid.trim()) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await cardTerminalApi.changePin(selectedUid.trim(), oldPinInput.trim(), newPinInput.trim());
      setOldPinInput("");
      setNewPinInput("");
      setNotice("Đổi PIN thành công! Applet đã tự động mã hóa lại EEPROM theo khóa PIN mới.");
      pushTrace({
        title: `CHANGE_PIN (${selectedUid})`,
        status: "OK",
        details: ["INS_CHANGE_PIN (80 24) -> SW=9000 | Đã re-encrypt EEPROM bằng SHA-256(PIN mới)"],
      });
      await inspectSelectedCard(selectedUid.trim());
    } catch (err) {
      const msg = err instanceof ApiClientError ? err.message : "Đổi PIN thất bại.";
      setError(msg);
      pushTrace({
        title: `CHANGE_PIN (${selectedUid})`,
        status: "ERROR",
        details: [msg],
      });
    } finally {
      setBusy(false);
    }
  };

  // 4a. Generate RSA Challenge
  const handleCreateChallenge = async (action: "BORROW" | "RETURN" | "RENEW", targetRef: string) => {
    if (!selectedUid.trim() || !targetRef) return;
    setBusy(true);
    setError(null);
    try {
      const ch = await cardTerminalApi.createChallenge(selectedUid.trim(), action, targetRef);
      setActiveChallenge(ch);
      pushTrace({
        title: `ISSUE_RSA_CHALLENGE (${action})`,
        status: "OK",
        details: [
          `Nonce: ${ch.nonce}`,
          `Public Key Fingerprint: ${ch.publicKeyFingerprint}`,
        ],
        payload: ch.canonicalPayload,
      });
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Không thể tạo challenge.");
    } finally {
      setBusy(false);
    }
  };

  // 4b. Borrow Book with PIN + RSA Signature
  const handleBorrowBook = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedUid.trim() || !selectedBookCode) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const chId =
        activeChallenge && activeChallenge.action === "BORROW" && activeChallenge.targetRef === selectedBookCode
          ? activeChallenge.challengeId
          : undefined;
      const res = await cardTerminalApi.borrowBook(
        selectedUid.trim(),
        selectedBookCode,
        loanPinInput.trim(),
        chId
      );
      setActiveChallenge(null);
      setNotice(
        `Mượn sách ${res.loan.bookCode} thành công! Hạn trả: ${new Date(res.loan.dueDate).toLocaleDateString("vi-VN")}`
      );
      pushTrace({
        title: `BORROW_BOOK + RSA_SIGN (${res.loan.bookCode})`,
        status: "OK",
        details: [
          `Algorithm: ${res.rsaAlgorithm} | Fingerprint: ${res.publicKeyFingerprint}`,
          `Signature Verified: ${res.signatureVerified ? "TRUE (Hợp lệ)" : "FALSE"}`,
        ],
        cmdHex: res.signApdu?.requestApduHex,
        respHex: res.signApdu?.responseApduHex,
        payload: res.canonicalPayload,
        signatureB64: res.signatureBase64,
      });
      const { booksRes } = await loadBootstrap();
      setBooksList(booksRes.items);
      await inspectSelectedCard(selectedUid.trim());
    } catch (err) {
      const msg = err instanceof ApiClientError ? err.message : "Mượn sách thất bại.";
      setError(msg);
      pushTrace({
        title: `BORROW_BOOK (${selectedBookCode})`,
        status: "ERROR",
        details: [msg],
      });
      await inspectSelectedCard(selectedUid.trim());
    } finally {
      setBusy(false);
    }
  };

  // 4c. Return or Renew Loan with PIN + RSA Signature
  const handleLoanAction = async (loanId: string, action: "RETURN" | "RENEW") => {
    if (!selectedUid.trim()) return;
    if (!/^\d{6}$/.test(loanPinInput.trim())) {
      setError("Vui lòng nhập mã PIN 6 số ở ô PIN giao dịch để ký lệnh trên thẻ ảo.");
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res =
        action === "RETURN"
          ? await cardTerminalApi.returnBook(loanId, selectedUid.trim(), loanPinInput.trim())
          : await cardTerminalApi.renewLoan(loanId, selectedUid.trim(), loanPinInput.trim());

      setNotice(
        action === "RETURN"
          ? `Trả sách ${res.loan.bookCode} thành công!` +
              (res.loan.fineAmount > 0 ? ` Phí phạt quá hạn: ${res.loan.fineAmount.toLocaleString("vi-VN")}đ` : "")
          : `Gia hạn sách ${res.loan.bookCode} thành công! Hạn trả mới: ${new Date(res.loan.dueDate).toLocaleDateString("vi-VN")}`
      );
      pushTrace({
        title: `${action}_BOOK + RSA_SIGN (${res.loan.bookCode})`,
        status: "OK",
        details: [
          `Algorithm: ${res.rsaAlgorithm} | Signature Verified: ${res.signatureVerified ? "TRUE" : "FALSE"}`,
          action === "RETURN"
            ? `Overdue: ${res.loan.overdueDays} ngày | Fine: ${res.loan.fineAmount.toLocaleString("vi-VN")}đ`
            : `Renewals: ${res.loan.renewalCount}/${res.loan.maxRenewals}`,
        ],
        cmdHex: res.signApdu?.requestApduHex,
        respHex: res.signApdu?.responseApduHex,
        payload: res.canonicalPayload,
        signatureB64: res.signatureBase64,
      });
      const { booksRes } = await loadBootstrap();
      setBooksList(booksRes.items);
      await inspectSelectedCard(selectedUid.trim());
    } catch (err) {
      const msg = err instanceof ApiClientError ? err.message : "Thao tác thất bại.";
      setError(msg);
      pushTrace({
        title: `${action}_BOOK`,
        status: "ERROR",
        details: [msg],
      });
      await inspectSelectedCard(selectedUid.trim());
    } finally {
      setBusy(false);
    }
  };

  return (
    <AdminShell>
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 mb-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight flex items-center gap-2">
            <Cpu className="h-6 w-6 text-teal-700" />
            Trạm Demo Thẻ Thông Minh Ảo (jCardSim + RSA-2048)
          </h1>
          <p className="text-sm text-slate-500 mt-0.5">
            Cấp thẻ, xác thực PIN, đổi PIN, quản lý thông tin cá nhân trên EEPROM và ký số giao dịch mượn trả sách
          </p>
        </div>
      </div>

      {/* Active Card Selector */}
      <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm mb-6 flex flex-col lg:flex-row gap-4 items-stretch lg:items-center justify-between">
        <div className="flex flex-col sm:flex-row gap-2 flex-1">
          <select
            value={selectedUid}
            onChange={(e) => {
              setSelectedUid(e.target.value);
              setVerifiedSession(null);
            }}
            className="rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm font-mono focus:border-teal-600 focus:outline-none sm:w-64"
          >
            <option value="">-- Chọn thẻ đang có --</option>
            {cardsList.map((c) => (
              <option key={c.id} value={c.cardUid}>
                {c.cardUid} ({c.status})
              </option>
            ))}
          </select>
          <input
            type="text"
            value={selectedUid}
            onChange={(e) => setSelectedUid(e.target.value)}
            placeholder="Hoặc nhập Card UID..."
            className="flex-1 rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono focus:border-teal-600 focus:outline-none"
          />
          <button
            type="button"
            onClick={() => inspectSelectedCard()}
            className="inline-flex items-center justify-center gap-1.5 rounded-xl bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-800 cursor-pointer"
          >
            <RefreshCw className="h-4 w-4" />
            Đọc thẻ ảo
          </button>
        </div>

        {cardStatus && (
          <div className="flex flex-wrap items-center gap-3 text-xs bg-slate-50 px-3.5 py-2 rounded-xl border border-slate-200">
            <CardStatusBadge status={cardStatus.status} />
            <span>
              PIN còn: <strong>{cardStatus.pinAttemptsRemaining}/{cardStatus.maxPinAttempts}</strong>
            </span>
            {publicKeyInfo?.fingerprint && (
              <span className="font-mono text-teal-800 bg-teal-50 px-2 py-0.5 rounded-md">
                RSA FP: {publicKeyInfo.fingerprint}
              </span>
            )}
          </div>
        )}
      </div>

      {error && (
        <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>
      )}
      {notice && (
        <div className="mb-4 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
          {notice}
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Left Column: Operations */}
        <div className="lg:col-span-7 space-y-5">
          {/* Tabs */}
          <div className="flex flex-wrap gap-1.5 rounded-2xl border border-slate-200 bg-white p-1.5 shadow-sm">
            {[
              { id: "issue" as const, label: "1. Cấp thẻ", icon: CreditCard },
              { id: "profile" as const, label: "2. Xác thực & Hồ sơ", icon: UserCheck },
              { id: "pin" as const, label: "3. Đổi PIN", icon: KeyRound },
              { id: "loans" as const, label: "4. Mượn / Trả (RSA)", icon: Repeat },
            ].map((tab) => {
              const Icon = tab.icon;
              return (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setActiveTab(tab.id)}
                  className={`flex-1 inline-flex items-center justify-center gap-1.5 rounded-xl px-3 py-2 text-xs font-semibold transition-colors cursor-pointer ${
                    activeTab === tab.id
                      ? "bg-teal-700 text-white shadow-sm"
                      : "text-slate-600 hover:bg-slate-100"
                  }`}
                >
                  <Icon className="h-3.5 w-3.5" />
                  {tab.label}
                </button>
              );
            })}
          </div>

          {/* Tab 1: Issue New Card */}
          {activeTab === "issue" && (
            <form onSubmit={handleIssueCard} className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm space-y-4">
              <h2 className="text-base font-bold text-slate-900">Cấp thẻ thư viện mới lên jCardSim</h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <input
                  type="text"
                  required
                  value={newCardUid}
                  onChange={(e) => setNewCardUid(e.target.value)}
                  placeholder="Card UID"
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono"
                />
                <input
                  type="password"
                  required
                  pattern="\d{6}"
                  maxLength={6}
                  value={newCardPin}
                  onChange={(e) => setNewCardPin(e.target.value)}
                  placeholder="PIN 6 số"
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono"
                />
                <input
                  type="text"
                  required
                  value={newReaderCode}
                  onChange={(e) => setNewReaderCode(e.target.value)}
                  placeholder="Mã độc giả"
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm"
                />
                <input
                  type="text"
                  required
                  value={newStudentId}
                  onChange={(e) => setNewStudentId(e.target.value)}
                  placeholder="Mã sinh viên"
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm"
                />
                <input
                  type="text"
                  required
                  value={newFullName}
                  onChange={(e) => setNewFullName(e.target.value)}
                  placeholder="Họ và tên"
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm sm:col-span-2"
                />
                <input
                  type="date"
                  required
                  value={newDob}
                  onChange={(e) => setNewDob(e.target.value)}
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm"
                />
                <input
                  type="email"
                  required
                  value={newEmail}
                  onChange={(e) => setNewEmail(e.target.value)}
                  placeholder="Email"
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm"
                />
              </div>
              <button
                type="submit"
                disabled={busy}
                className="rounded-xl bg-teal-700 px-4 py-2.5 text-sm font-semibold text-white hover:bg-teal-800 cursor-pointer"
              >
                {busy ? "Đang cài đặt Applet & RSA-2048..." : "Cấp thẻ & Sinh khóa RSA trên thẻ ảo"}
              </button>
            </form>
          )}

          {/* Tab 2: Verify PIN & Manage Profile */}
          {activeTab === "profile" && (
            <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm space-y-5">
              <form onSubmit={handleVerifyPin} className="space-y-3">
                <h2 className="text-base font-bold text-slate-900">Xác thực mã PIN & Đọc EEPROM thẻ ảo</h2>
                <div className="flex gap-2">
                  <input
                    type="password"
                    required
                    pattern="\d{6}"
                    maxLength={6}
                    value={verifyPinInput}
                    onChange={(e) => setVerifyPinInput(e.target.value)}
                    placeholder="Nhập PIN 6 số..."
                    className="flex-1 rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono"
                  />
                  <button
                    type="submit"
                    disabled={busy || !selectedUid}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-teal-700 px-4 py-2 text-sm font-semibold text-white hover:bg-teal-800 disabled:opacity-50 cursor-pointer"
                  >
                    <LockOpen className="h-4 w-4" />
                    Verify PIN
                  </button>
                </div>
              </form>

              {verifiedSession && (
                <form onSubmit={handleUpdateProfile} className="border-t border-slate-200 pt-4 space-y-3">
                  <div className="flex items-center justify-between">
                    <span className="text-sm font-semibold text-emerald-700 flex items-center gap-1.5">
                      <CheckCircle2 className="h-4 w-4" />
                      Hồ sơ giải mã từ EEPROM ({verifiedSession.profile.readerCode})
                    </span>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                    <input
                      type="text"
                      required
                      value={editFullName}
                      onChange={(e) => setEditFullName(e.target.value)}
                      placeholder="Họ và tên"
                      className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm sm:col-span-2"
                    />
                    <input
                      type="text"
                      required
                      value={editStudentId}
                      onChange={(e) => setEditStudentId(e.target.value)}
                      placeholder="Mã sinh viên"
                      className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm"
                    />
                    <input
                      type="date"
                      required
                      value={editDob}
                      onChange={(e) => setEditDob(e.target.value)}
                      className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm"
                    />
                    <input
                      type="email"
                      required
                      value={editEmail}
                      onChange={(e) => setEditEmail(e.target.value)}
                      placeholder="Email"
                      className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm sm:col-span-2"
                    />
                  </div>
                  <button
                    type="submit"
                    disabled={busy}
                    className="rounded-xl bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-800 cursor-pointer"
                  >
                    Cập nhật & Ghi lại EEPROM thẻ ảo
                  </button>
                </form>
              )}
            </div>
          )}

          {/* Tab 3: Change PIN */}
          {activeTab === "pin" && (
            <form onSubmit={handleChangePin} className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm space-y-4">
              <h2 className="text-base font-bold text-slate-900">Đổi mã PIN trên thẻ ảo (INS_CHANGE_PIN)</h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <input
                  type="password"
                  required
                  pattern="\d{6}"
                  maxLength={6}
                  value={oldPinInput}
                  onChange={(e) => setOldPinInput(e.target.value)}
                  placeholder="PIN hiện tại (6 số)"
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono"
                />
                <input
                  type="password"
                  required
                  pattern="\d{6}"
                  maxLength={6}
                  value={newPinInput}
                  onChange={(e) => setNewPinInput(e.target.value)}
                  placeholder="PIN mới (6 số)"
                  className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono"
                />
              </div>
              <button
                type="submit"
                disabled={busy || !selectedUid}
                className="rounded-xl bg-teal-700 px-4 py-2.5 text-sm font-semibold text-white hover:bg-teal-800 disabled:opacity-50 cursor-pointer"
              >
                Thực thi CHANGE_PIN & Mã hóa lại EEPROM
              </button>
            </form>
          )}

          {/* Tab 4: Borrow / Return / Renew with PIN + RSA */}
          {activeTab === "loans" && (
            <div className="space-y-4">
              <form onSubmit={handleBorrowBook} className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm space-y-4">
                <h2 className="text-base font-bold text-slate-900 flex items-center gap-2">
                  <BookOpen className="h-4 w-4 text-teal-700" />
                  Mượn sách (Xác thực PIN + Ký RSA-2048 trên thẻ ảo)
                </h2>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <select
                    value={selectedBookCode}
                    onChange={(e) => setSelectedBookCode(e.target.value)}
                    className="rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm"
                  >
                    <option value="">-- Chọn sách cần mượn --</option>
                    {booksList.map((b) => (
                      <option key={b.id} value={b.bookCode}>
                        {b.bookCode} — {b.title} (Còn {b.availableQuantity})
                      </option>
                    ))}
                  </select>
                  <input
                    type="password"
                    required
                    pattern="\d{6}"
                    maxLength={6}
                    value={loanPinInput}
                    onChange={(e) => setLoanPinInput(e.target.value)}
                    placeholder="Mã PIN giao dịch (6 số)"
                    className="rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono"
                  />
                </div>

                {activeChallenge && (
                  <div className="rounded-xl bg-slate-900 text-emerald-300 p-3 text-[11px] font-mono overflow-x-auto">
                    <div>Challenge Nonce: {activeChallenge.nonce}</div>
                    <div>Payload: {activeChallenge.canonicalPayload}</div>
                  </div>
                )}

                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={busy || !selectedUid || !selectedBookCode}
                    onClick={() => handleCreateChallenge("BORROW", selectedBookCode)}
                    className="rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50 cursor-pointer"
                  >
                    1. Tạo Challenge Nonce
                  </button>
                  <button
                    type="submit"
                    disabled={busy || !selectedUid || !selectedBookCode}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-teal-700 px-4 py-2 text-sm font-semibold text-white hover:bg-teal-800 disabled:opacity-50 cursor-pointer"
                  >
                    <ShieldCheck className="h-4 w-4" />
                    2. Xác thực PIN & Ký RSA Mượn sách
                  </button>
                </div>
              </form>

              {/* Card Loans */}
              <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
                <h3 className="text-sm font-bold text-slate-900 mb-3">Danh sách sách của thẻ {selectedUid || "..."}</h3>
                {cardLoans.length === 0 ? (
                  <p className="text-xs text-slate-500">Thẻ này chưa có giao dịch mượn trả nào.</p>
                ) : (
                  <div className="space-y-2.5">
                    {cardLoans.map((l) => (
                      <div
                        key={l.id}
                        className="rounded-xl border border-slate-200 p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-xs"
                      >
                        <div className="space-y-1">
                          <div className="font-semibold text-slate-900">
                            {l.bookTitle} <span className="font-mono text-slate-500">({l.bookCode})</span>
                          </div>
                          <div className="flex flex-wrap items-center gap-2">
                            <BorrowStatusBadge status={l.status} />
                            <FineStatusBadge status={l.fineStatus} />
                            <span className="text-slate-500">
                              Hạn: {new Date(l.dueDate).toLocaleDateString("vi-VN")} | Gia hạn: {l.renewalCount}/{l.maxRenewals}
                            </span>
                          </div>
                        </div>
                        {l.status === "BORROWED" && (
                          <div className="flex items-center gap-1.5 shrink-0">
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => handleLoanAction(l.id, "RENEW")}
                              className="rounded-lg border border-sky-200 bg-sky-50 px-2.5 py-1.5 font-medium text-sky-800 hover:bg-sky-100 cursor-pointer"
                            >
                              Gia hạn
                            </button>
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => handleLoanAction(l.id, "RETURN")}
                              className="rounded-lg border border-emerald-200 bg-emerald-50 px-2.5 py-1.5 font-medium text-emerald-800 hover:bg-emerald-100 cursor-pointer"
                            >
                              Trả sách
                            </button>
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}
        </div>

        {/* Right Column: Live APDU & RSA Inspector */}
        <div className="lg:col-span-5 rounded-2xl border border-slate-800 bg-slate-950 text-slate-100 p-5 shadow-lg flex flex-col max-h-[760px]">
          <div className="flex items-center justify-between border-b border-slate-800 pb-3 mb-4">
            <div className="flex items-center gap-2 text-sm font-bold text-teal-400">
              <Terminal className="h-4 w-4" />
              APDU & RSA-2048 Security Inspector
            </div>
            {simStatus && (
              <span className="text-[11px] font-mono text-slate-400">AID: {simStatus.appletAid}</span>
            )}
          </div>

          <div className="flex-1 overflow-y-auto space-y-3 pr-1">
            {traces.length === 0 ? (
              <div className="text-xs text-slate-400 py-8 text-center">
                Bấm &ldquo;Đọc thẻ ảo&rdquo; hoặc thực hiện bất kỳ thao tác nào bên trái để xem log lệnh APDU và chữ ký số RSA-2048.
              </div>
            ) : (
              traces.map((t) => (
                <div key={t.id} className="rounded-xl border border-slate-800 bg-slate-900/80 p-3 text-[11px] space-y-1.5">
                  <div className="flex items-center justify-between">
                    <span className="font-bold text-slate-200">{t.title}</span>
                    <span
                      className={`px-2 py-0.5 rounded text-[10px] font-bold ${
                        t.status === "OK" ? "bg-emerald-950 text-emerald-400" : "bg-rose-950 text-rose-400"
                      }`}
                    >
                      {t.status} • {t.time}
                    </span>
                  </div>
                  {t.details.map((d, idx) => (
                    <div key={idx} className="text-slate-300">
                      {d}
                    </div>
                  ))}
                  {t.cmdHex && (
                    <div className="font-mono text-amber-300 break-all">CMD: {t.cmdHex}</div>
                  )}
                  {t.respHex && (
                    <div className="font-mono text-sky-300 break-all">RESP: {t.respHex}</div>
                  )}
                  {t.payload && (
                    <div className="font-mono text-emerald-300 break-all">PAYLOAD: {t.payload}</div>
                  )}
                  {t.signatureB64 && (
                    <div className="font-mono text-purple-300 break-all">
                      RSA SIG: {t.signatureB64.slice(0, 72)}...
                    </div>
                  )}
                </div>
              ))
            )}
          </div>
        </div>
      </div>
    </AdminShell>
  );
}

export default function TerminalPage() {
  return (
    <Suspense fallback={<div className="min-h-screen flex items-center justify-center bg-slate-50 text-sm text-slate-500">Đang khởi tạo trạm thẻ ảo...</div>}>
      <TerminalContent />
    </Suspense>
  );
}
