/** Vị trí cắt để hiện ít nhất `target` ký tự mà không cắt ngang một từ. */
export function revealEnd(content: string, target: number): number {
  if (target <= 0) return 0
  if (target >= content.length) return content.length
  const boundary = content.slice(target).search(/\s/)
  return boundary === -1 ? content.length : target + boundary
}
