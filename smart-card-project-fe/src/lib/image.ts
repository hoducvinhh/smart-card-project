const ALLOWED_TYPES = new Set(["image/jpeg", "image/png", "image/webp"]);
const MAX_AVATAR_BYTES = 512000;

export async function readImageFileAsBase64(file: File): Promise<{
  base64: string;
  contentType: string;
  previewDataUrl: string;
}> {
  const contentType = file.type.toLowerCase();
  if (!ALLOWED_TYPES.has(contentType)) {
    throw new Error("Chỉ hỗ trợ ảnh định dạng PNG, JPEG hoặc WEBP.");
  }
  if (file.size === 0 || file.size > MAX_AVATAR_BYTES) {
    throw new Error("Kích thước ảnh không được vượt quá 500 KB.");
  }

  const dataUrl = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ""));
    reader.onerror = () => reject(new Error("Không thể đọc file ảnh."));
    reader.readAsDataURL(file);
  });

  const commaIndex = dataUrl.indexOf(",");
  const base64 = commaIndex >= 0 ? dataUrl.slice(commaIndex + 1) : dataUrl;
  return { base64, contentType, previewDataUrl: dataUrl };
}
