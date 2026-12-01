import type { AuditResultStatus, CardStatus } from "@/lib/types";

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
