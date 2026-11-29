export type Category = 'folder' | 'image' | 'video' | 'audio' | 'document' | 'archive' | 'code' | 'other'

const groups: Record<Exclude<Category, 'folder' | 'other'>, string[]> = {
  image: ['jpg', 'jpeg', 'png', 'gif', 'webp', 'avif', 'bmp', 'svg', 'heic', 'heif'],
  video: ['mp4', 'm4v', 'mov', 'webm', 'mkv', 'avi', '3gp'],
  audio: ['mp3', 'm4a', 'aac', 'wav', 'ogg', 'oga', 'opus', 'flac'],
  document: ['pdf', 'txt', 'md', 'rtf', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'odt', 'csv', 'epub'],
  archive: ['zip', 'rar', '7z', 'tar', 'gz', 'tgz', 'bz2', 'xz', 'apk'],
  code: ['js', 'ts', 'tsx', 'jsx', 'json', 'html', 'css', 'kt', 'java', 'py', 'sh', 'xml', 'yml', 'yaml', 'c', 'cpp', 'h', 'rs', 'go'],
}
const byExt = new Map<string, Category>()
for (const [cat, exts] of Object.entries(groups)) exts.forEach((x) => byExt.set(x, cat as Category))

export const extOf = (name: string) => (name.includes('.') ? name.split('.').pop()!.toLowerCase() : '')
export function categoryOf(e: { name: string; directory: boolean }): Category {
  return e.directory ? 'folder' : byExt.get(extOf(e.name)) ?? 'other'
}
export const isPreviewable = (c: Category) => c === 'image' || c === 'video' || c === 'audio'
