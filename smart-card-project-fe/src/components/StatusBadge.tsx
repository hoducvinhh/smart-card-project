import type { AuditResultStatus, BookStatus, BorrowStatus, CardStatus, FineStatus } from "@/lib/types";

export function CardStatusBadge({ status }: { status: CardStatus }) {
  const styles: Record<CardStatus, string> = {
    ACTIVE: "bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20",
    LOCKED: "bg-amber-50 text-amber-700 ring-1 ring-amber-600/20",
    DISABLED: "bg-rose-50 text-rose-700 ring-1 ring-rose-600/20",
  };
  const labels: Record<CardStatus, string> = {
    ACTIVE: "Hoạt động",
    LOCKED: "Đã khóa",
    DISABLED: "Đã đóng (Xóa mềm)",
  };
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium ${styles[status]}`}>
      {labels[status]}
    </span>
  );
}

export function BookStatusBadge({ status }: { status: BookStatus }) {
  const styles: Record<BookStatus, string> = {
    AVAILABLE: "bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20",
    OUT_OF_STOCK: "bg-amber-50 text-amber-700 ring-1 ring-amber-600/20",
    MAINTENANCE: "bg-sky-50 text-sky-700 ring-1 ring-sky-600/20",
    ARCHIVED: "bg-slate-100 text-slate-600 ring-1 ring-slate-400/30",
  };
  const labels: Record<BookStatus, string> = {
    AVAILABLE: "Còn sách",
    OUT_OF_STOCK: "Hết sách",
    MAINTENANCE: "Bảo trì",
    ARCHIVED: "Lưu trữ",
  };
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium ${styles[status]}`}>
      {labels[status]}
    </span>
  );
}

export function BorrowStatusBadge({ status }: { status: BorrowStatus }) {
  const styles: Record<BorrowStatus, string> = {
    BORROWED: "bg-sky-50 text-sky-700 ring-1 ring-sky-600/20",
    RETURNED: "bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20",
    OVERDUE_RETURNED: "bg-rose-50 text-rose-700 ring-1 ring-rose-600/20",
  };
  const labels: Record<BorrowStatus, string> = {
    BORROWED: "Đang mượn",
    RETURNED: "Đã trả đúng hạn",
    OVERDUE_RETURNED: "Đã trả trễ hạn",
  };
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium ${styles[status]}`}>
      {labels[status]}
    </span>
  );
}

export function FineStatusBadge({ status }: { status: FineStatus }) {
  const styles: Record<FineStatus, string> = {
    NONE: "bg-slate-100 text-slate-600",
    UNPAID: "bg-rose-50 text-rose-700 ring-1 ring-rose-600/20",
    PAID: "bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20",
    WAIVED: "bg-teal-50 text-teal-700 ring-1 ring-teal-600/20",
  };
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium ${styles[status]}`}>
      {status}
    </span>
  );
}

export function AuditResultBadge({ status }: { status: AuditResultStatus }) {
  const style =
    status === "SUCCESS"
      ? "bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20"
      : "bg-rose-50 text-rose-700 ring-1 ring-rose-600/20";
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium ${style}`}>
      {status}
    </span>
  );
}
