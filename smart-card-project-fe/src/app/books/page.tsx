"use client";

import { useCallback, useEffect, useState } from "react";
import { Archive, BookOpen, Edit3, PlusCircle, RefreshCw, Search, X } from "lucide-react";
import { AdminShell } from "@/components/AdminShell";
import { BookStatusBadge } from "@/components/StatusBadge";
import { adminApi, ApiClientError } from "@/lib/api";
import type { BookRequest, BookResponse, BookStatus } from "@/lib/types";

export default function BooksPage() {
  const [books, setBooks] = useState<BookResponse[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const [keyword, setKeyword] = useState("");
  const [categoryFilter, setCategoryFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState<BookStatus | "">("");

  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [refreshKey, setRefreshKey] = useState(0);

  // Create / Edit Modal state
  const [modalOpen, setModalOpen] = useState(false);
  const [editingCode, setEditingCode] = useState<string | null>(null);
  const [formBookCode, setFormBookCode] = useState("");
  const [formTitle, setFormTitle] = useState("");
  const [formAuthor, setFormAuthor] = useState("");
  const [formCategory, setFormCategory] = useState("");
  const [formTotalQty, setFormTotalQty] = useState(5);
  const [formStatus, setFormStatus] = useState<BookStatus>("AVAILABLE");

  const fetchBooks = useCallback(async () => {
    return adminApi.listBooks({
      keyword,
      category: categoryFilter,
      status: statusFilter,
      page,
      size: 12,
    });
  }, [keyword, categoryFilter, statusFilter, page]);

  useEffect(() => {
    let cancelled = false;
    fetchBooks()
      .then((res) => {
        if (cancelled) return;
        setBooks(res.items);
        setTotalPages(res.totalPages);
        setTotalElements(res.totalElements);
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setError(err instanceof ApiClientError ? err.message : "Không thể tải danh mục sách.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [fetchBooks, refreshKey]);

  const handleRefresh = () => {
    setLoading(true);
    setRefreshKey((k) => k + 1);
  };

  const openCreateModal = () => {
    setEditingCode(null);
    setFormBookCode("");
    setFormTitle("");
    setFormAuthor("");
    setFormCategory("");
    setFormTotalQty(5);
    setFormStatus("AVAILABLE");
    setError(null);
    setModalOpen(true);
  };

  const openEditModal = (book: BookResponse) => {
    setEditingCode(book.bookCode);
    setFormBookCode(book.bookCode);
    setFormTitle(book.title);
    setFormAuthor(book.author);
    setFormCategory(book.category);
    setFormTotalQty(book.totalQuantity);
    setFormStatus(book.status);
    setError(null);
    setModalOpen(true);
  };

  const handleSubmitBook = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setNotice(null);
    const payload: BookRequest = {
      bookCode: formBookCode.trim(),
      title: formTitle.trim(),
      author: formAuthor.trim(),
      category: formCategory.trim(),
      totalQuantity: Number(formTotalQty),
      status: formStatus,
    };

    try {
      if (editingCode) {
        await adminApi.updateBook(editingCode, payload);
        setNotice(`Đã cập nhật sách ${editingCode}.`);
      } else {
        await adminApi.createBook(payload);
        setNotice(`Đã thêm sách mới ${payload.bookCode}.`);
      }
      setModalOpen(false);
      handleRefresh();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Lưu sách thất bại.");
    } finally {
      setBusy(false);
    }
  };

  const handleArchive = async (bookCode: string) => {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await adminApi.archiveBook(bookCode);
      setNotice(`Đã lưu trữ sách ${bookCode}.`);
      handleRefresh();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Không thể lưu trữ sách.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <AdminShell>
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 mb-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight">Quản lý Thông tin Sách</h1>
          <p className="text-sm text-slate-500 mt-0.5">
            Quản lý mã sách, tên sách, tác giả, thể loại, số lượng tồn kho và tình trạng lưu hành
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={handleRefresh}
            className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
          >
            <RefreshCw className="h-4 w-4" />
            Làm mới
          </button>
          <button
            type="button"
            onClick={openCreateModal}
            className="inline-flex items-center gap-1.5 rounded-xl bg-teal-700 px-4 py-2 text-sm font-semibold text-white shadow-sm hover:bg-teal-800 cursor-pointer"
          >
            <PlusCircle className="h-4 w-4" />
            Thêm sách mới
          </button>
        </div>
      </div>

      {/* Filters */}
      <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm mb-6 grid grid-cols-1 md:grid-cols-3 gap-3">
        <div className="relative">
          <Search className="h-4 w-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={keyword}
            onChange={(e) => {
              setPage(0);
              setKeyword(e.target.value);
            }}
            placeholder="Tìm theo mã sách, tên sách, tác giả..."
            className="w-full rounded-xl border border-slate-200 pl-10 pr-4 py-2 text-sm focus:border-teal-600 focus:outline-none"
          />
        </div>
        <input
          type="text"
          value={categoryFilter}
          onChange={(e) => {
            setPage(0);
            setCategoryFilter(e.target.value);
          }}
          placeholder="Lọc thể loại (VD: CNTT, Mật mã)..."
          className="w-full rounded-xl border border-slate-200 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
        />
        <select
          value={statusFilter}
          onChange={(e) => {
            setPage(0);
            setStatusFilter(e.target.value as BookStatus | "");
          }}
          className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm text-slate-700 focus:border-teal-600 focus:outline-none"
        >
          <option value="">Tất cả tình trạng</option>
          <option value="AVAILABLE">Còn sách (AVAILABLE)</option>
          <option value="OUT_OF_STOCK">Hết sách (OUT_OF_STOCK)</option>
          <option value="MAINTENANCE">Bảo trì (MAINTENANCE)</option>
          <option value="ARCHIVED">Lưu trữ (ARCHIVED)</option>
        </select>
      </div>

      {error && (
        <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>
      )}
      {notice && (
        <div className="mb-4 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
          {notice}
        </div>
      )}

      {/* Table */}
      <div className="rounded-2xl border border-slate-200 bg-white shadow-sm overflow-hidden">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-200 text-sm">
            <thead className="bg-slate-50 text-left text-xs font-semibold uppercase tracking-wider text-slate-500">
              <tr>
                <th className="px-5 py-3.5">Mã sách</th>
                <th className="px-5 py-3.5">Tên sách</th>
                <th className="px-5 py-3.5">Tác giả</th>
                <th className="px-5 py-3.5">Thể loại</th>
                <th className="px-5 py-3.5">Số lượng (Còn / Tổng)</th>
                <th className="px-5 py-3.5">Tình trạng</th>
                <th className="px-5 py-3.5 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr>
                  <td colSpan={7} className="px-5 py-10 text-center text-slate-500">
                    Đang tải danh mục sách...
                  </td>
                </tr>
              ) : books.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-5 py-10 text-center text-slate-500">
                    Chưa có sách nào phù hợp.
                  </td>
                </tr>
              ) : (
                books.map((book) => (
                  <tr key={book.id} className="hover:bg-slate-50/80">
                    <td className="px-5 py-3.5 font-mono font-semibold text-slate-900">{book.bookCode}</td>
                    <td className="px-5 py-3.5 font-medium text-slate-900 flex items-center gap-2">
                      <BookOpen className="h-4 w-4 text-teal-700 shrink-0" />
                      <span>{book.title}</span>
                    </td>
                    <td className="px-5 py-3.5 text-slate-700">{book.author}</td>
                    <td className="px-5 py-3.5 text-slate-600">{book.category}</td>
                    <td className="px-5 py-3.5 font-semibold text-slate-800">
                      {book.availableQuantity} / {book.totalQuantity}
                    </td>
                    <td className="px-5 py-3.5">
                      <BookStatusBadge status={book.status} />
                    </td>
                    <td className="px-5 py-3.5 text-right">
                      <div className="inline-flex items-center gap-1.5">
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => openEditModal(book)}
                          className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 cursor-pointer"
                        >
                          <Edit3 className="h-3.5 w-3.5" />
                          Sửa
                        </button>
                        {book.status !== "ARCHIVED" && (
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() => handleArchive(book.bookCode)}
                            className="inline-flex items-center gap-1 rounded-lg border border-rose-200 bg-rose-50 px-2.5 py-1.5 text-xs font-medium text-rose-700 hover:bg-rose-100 cursor-pointer"
                          >
                            <Archive className="h-3.5 w-3.5" />
                            Lưu trữ
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        <div className="flex items-center justify-between border-t border-slate-200 bg-slate-50 px-5 py-3 text-xs text-slate-600">
          <span>
            Tổng cộng <strong>{totalElements}</strong> đầu sách (Trang {totalPages === 0 ? 0 : page + 1}/{totalPages})
          </span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={page <= 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              className="rounded-lg border border-slate-200 bg-white px-3 py-1 font-medium disabled:opacity-40 cursor-pointer"
            >
              Trước
            </button>
            <button
              type="button"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((p) => p + 1)}
              className="rounded-lg border border-slate-200 bg-white px-3 py-1 font-medium disabled:opacity-40 cursor-pointer"
            >
              Sau
            </button>
          </div>
        </div>
      </div>

      {/* Modal Add / Edit Book */}
      {modalOpen && (
        <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
          <div className="w-full max-w-lg rounded-2xl bg-white p-6 shadow-2xl border border-slate-200">
            <div className="flex items-center justify-between border-b border-slate-100 pb-3 mb-4">
              <h2 className="text-lg font-bold text-slate-900">
                {editingCode ? `Cập nhật sách ${editingCode}` : "Thêm đầu sách mới"}
              </h2>
              <button
                type="button"
                onClick={() => setModalOpen(false)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 cursor-pointer"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <form onSubmit={handleSubmitBook} className="space-y-4">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">Mã sách *</label>
                  <input
                    type="text"
                    required
                    disabled={Boolean(editingCode)}
                    value={formBookCode}
                    onChange={(e) => setFormBookCode(e.target.value)}
                    placeholder="BOOK-001"
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono disabled:bg-slate-100 focus:border-teal-600 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">Thể loại *</label>
                  <input
                    type="text"
                    required
                    value={formCategory}
                    onChange={(e) => setFormCategory(e.target.value)}
                    placeholder="An toàn thông tin"
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                  />
                </div>
              </div>

              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">Tên sách *</label>
                <input
                  type="text"
                  required
                  value={formTitle}
                  onChange={(e) => setFormTitle(e.target.value)}
                  placeholder="Smart Card Application & Cryptography"
                  className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <div className="sm:col-span-2">
                  <label className="block text-sm font-medium text-slate-700 mb-1">Tác giả *</label>
                  <input
                    type="text"
                    required
                    value={formAuthor}
                    onChange={(e) => setFormAuthor(e.target.value)}
                    placeholder="Nguyễn Văn A"
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">Tổng SL *</label>
                  <input
                    type="number"
                    min={0}
                    required
                    value={formTotalQty}
                    onChange={(e) => setFormTotalQty(Number(e.target.value))}
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                  />
                </div>
              </div>

              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">Tình trạng</label>
                <select
                  value={formStatus}
                  onChange={(e) => setFormStatus(e.target.value as BookStatus)}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                >
                  <option value="AVAILABLE">AVAILABLE (Sẵn sàng)</option>
                  <option value="MAINTENANCE">MAINTENANCE (Bảo trì)</option>
                  <option value="ARCHIVED">ARCHIVED (Lưu trữ)</option>
                </select>
              </div>

              <div className="pt-2 flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setModalOpen(false)}
                  className="rounded-xl border border-slate-200 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={busy}
                  className="rounded-xl bg-teal-700 px-4 py-2 text-sm font-semibold text-white hover:bg-teal-800 disabled:opacity-60 cursor-pointer"
                >
                  {busy ? "Đang lưu..." : "Lưu sách"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </AdminShell>
  );
}
