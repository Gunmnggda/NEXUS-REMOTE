import React, { useEffect, useState } from 'react';
import {
  AlertTriangle,
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Copy,
  Download,
  FileCode2,
  Folder,
  FolderOpen,
  RefreshCw,
} from 'lucide-react';
import type { BackendUpdateStatus, ProjectTreeNode } from '../types/nexus';

interface ProjectBlueprintViewProps {
  token: string;
  backendUpdate: BackendUpdateStatus | null;
  onRefreshBackendUpdate: (force?: boolean) => Promise<void>;
  onAcknowledgeBackendUpdate: () => Promise<void>;
  onAfterWispbyteDownload: () => Promise<void>;
}

export const ProjectBlueprintView: React.FC<ProjectBlueprintViewProps> = ({
  token,
  backendUpdate,
  onRefreshBackendUpdate,
  onAcknowledgeBackendUpdate,
  onAfterWispbyteDownload,
}) => {
  const [tree, setTree] = useState<ProjectTreeNode[]>([]);
  const [expanded, setExpanded] = useState<Record<string, boolean>>({
    'android-controller': true,
    'android-agent': true,
    backend: true,
    database: true,
    documentation: true,
    deployment: true,
  });
  const [selectedPath, setSelectedPath] = useState<string | null>(null);
  const [fileContent, setFileContent] = useState<string>('');
  const [loadingFile, setLoadingFile] = useState(false);
  const [copied, setCopied] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [downloadingWispbyte, setDownloadingWispbyte] = useState(false);
  const [wispbyteNotice, setWispbyteNotice] = useState<string | null>(null);
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const [ackingUpdate, setAckingUpdate] = useState(false);

  useEffect(() => {
    fetch('/api/project/tree', {
      headers: { Authorization: `Bearer ${token}` },
    })
      .then((r) => r.json())
      .then((data) => {
        if (Array.isArray(data.tree)) {
          setTree(data.tree);
        }
      })
      .catch(() => {});
  }, [token]);

  const openFile = async (relPath: string) => {
    setSelectedPath(relPath);
    setLoadingFile(true);
    try {
      const res = await fetch(`/api/project/file?path=${encodeURIComponent(relPath)}`, {
        headers: { Authorization: `Bearer ${token}` },
      });
      const data = await res.json();
      setFileContent(data.content || '');
    } catch {
      setFileContent('Failed to load file content.');
    } finally {
      setLoadingFile(false);
    }
  };

  const handleDownloadZip = async () => {
    setDownloading(true);
    try {
      const res = await fetch('/api/project/download-zip', {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (!res.ok) return;
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'NEXUS-REMOTE-project.zip';
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } finally {
      setDownloading(false);
    }
  };

  const handleDownloadWispbyteZip = async (full = false) => {
    setDownloadingWispbyte(true);
    setWispbyteNotice(null);
    try {
      const res = await fetch(full ? '/api/project/download-wispbyte-zip?full=1' : '/api/project/download-wispbyte-zip', {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (!res.ok) {
        const errData = await res.json().catch(() => ({} as { error?: string }));
        setWispbyteNotice(errData.error || 'Tidak ada file backend server yang perlu diperbarui.');
        await onRefreshBackendUpdate(false);
        return;
      }
      const disposition = res.headers.get('Content-Disposition') || '';
      const nameMatch = /filename="([^"]+)"/i.exec(disposition);
      const included = res.headers.get('X-Nexus-Wispbyte-Included') || '';
      const mode = res.headers.get('X-Nexus-Wispbyte-Mode') || (full ? 'full' : 'delta');
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = nameMatch?.[1] || 'nexus-wispbyte-deploy.zip';
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      setWispbyteNotice(
        mode === 'delta'
          ? `ZIP pembaruan (hanya file berubah) diunduh: ${included || 'index.js'}`
          : 'ZIP lengkap Wispbyte berhasil dibuat dan diunduh.'
      );
      await onAfterWispbyteDownload();
    } finally {
      setDownloadingWispbyte(false);
    }
  };

  const handleCheckUpdate = async () => {
    setCheckingUpdate(true);
    try {
      await onRefreshBackendUpdate(true);
    } finally {
      setCheckingUpdate(false);
    }
  };

  const handleAckUpdate = async () => {
    setAckingUpdate(true);
    try {
      await onAcknowledgeBackendUpdate();
    } finally {
      setAckingUpdate(false);
    }
  };

  const renderNodes = (nodes: ProjectTreeNode[], depth = 0) =>
    nodes.map((node) => {
      if (node.type === 'dir') {
        const isOpen = Boolean(expanded[node.path]);
        return (
          <div key={node.path}>
            <button
              type="button"
              onClick={() => setExpanded((prev) => ({ ...prev, [node.path]: !isOpen }))}
              style={{ paddingLeft: `${depth * 14 + 8}px` }}
              className="w-full py-1.5 pr-2 rounded-lg text-left text-xs text-slate-200 hover:bg-white/5 flex items-center gap-1.5 cursor-pointer"
            >
              {isOpen ? <ChevronDown className="w-3.5 h-3.5 text-slate-400 shrink-0" /> : <ChevronRight className="w-3.5 h-3.5 text-slate-400 shrink-0" />}
              {isOpen ? <FolderOpen className="w-3.5 h-3.5 text-cyan-300 shrink-0" /> : <Folder className="w-3.5 h-3.5 text-cyan-300 shrink-0" />}
              <span className="truncate font-medium">{node.name}</span>
            </button>
            {isOpen && node.children && <div>{renderNodes(node.children, depth + 1)}</div>}
          </div>
        );
      }

      const active = selectedPath === node.path;
      return (
        <button
          key={node.path}
          type="button"
          onClick={() => openFile(node.path)}
          style={{ paddingLeft: `${depth * 14 + 26}px` }}
          className={`w-full py-1.5 pr-2 rounded-lg text-left text-xs flex items-center gap-1.5 cursor-pointer ${
            active ? 'bg-cyan-500/20 text-cyan-200' : 'text-slate-300 hover:bg-white/5'
          }`}
        >
          <FileCode2 className="w-3.5 h-3.5 text-slate-400 shrink-0" />
          <span className="truncate font-mono text-[11px]">{node.name}</span>
        </button>
      );
    });

  return (
    <div className="space-y-6">
      {backendUpdate && (
        <div
          className={`glass-panel rounded-3xl p-5 border ${
            backendUpdate.needsUpdate ? 'border-amber-300/40 bg-amber-950/20' : 'border-emerald-300/30 bg-emerald-950/15'
          }`}
        >
          <div className="flex flex-col lg:flex-row lg:items-start justify-between gap-4">
            <div className="space-y-2">
              <div className="flex items-center gap-2">
                {backendUpdate.needsUpdate ? (
                  <AlertTriangle className="w-4 h-4 text-amber-300 shrink-0" />
                ) : (
                  <CheckCircle2 className="w-4 h-4 text-emerald-300 shrink-0" />
                )}
                <h3 className="text-sm font-semibold text-white">
                  {backendUpdate.needsUpdate
                    ? 'Pemberitahuan: File Backend Website Perlu Diperbarui di Server'
                    : 'Status Backend & Website Wispbyte Terbaru'}
                </h3>
              </div>
              <p className="text-xs text-slate-200/90">{backendUpdate.message}</p>

              <div className="flex flex-wrap gap-4 text-[11px] text-slate-300/80 font-mono tabular-nums">
                <span>Build Hash: {backendUpdate.currentHash}</span>
                <span>
                  Terakhir Sinkron:{' '}
                  {backendUpdate.lastExportedAt
                    ? new Date(backendUpdate.lastExportedAt).toLocaleString('id-ID')
                    : 'Belum pernah'}
                </span>
                {backendUpdate.remoteVersion && <span>Rilis GitHub: v{backendUpdate.remoteVersion}</span>}
              </div>

              {backendUpdate.needsUpdate && backendUpdate.wispbyteArtifactsToReplace.length > 0 && (
                <div className="text-xs text-amber-200 pt-1">
                  File paket Wispbyte yang perlu diperbarui:{' '}
                  <span className="font-mono font-semibold text-white">
                    {backendUpdate.wispbyteArtifactsToReplace.join(', ')}
                  </span>
                </div>
              )}

              {backendUpdate.needsUpdate && backendUpdate.changedFiles.length > 0 && (
                <div className="mt-2 rounded-2xl bg-slate-950/45 border border-white/12 p-3">
                  <div className="text-[11px] font-medium text-slate-200 mb-1.5">
                    Daftar file sumber yang berubah ({backendUpdate.changedFiles.length}):
                  </div>
                  <div className="flex flex-wrap gap-1.5 max-h-24 overflow-y-auto">
                    {backendUpdate.changedFiles.map((file) => (
                      <span
                        key={file}
                        className="px-2.5 py-0.5 rounded-full bg-amber-500/15 border border-amber-300/30 font-mono text-[11px] text-amber-100"
                      >
                        {file}
                      </span>
                    ))}
                  </div>
                </div>
              )}
              {wispbyteNotice && (
                <div className="text-xs text-cyan-200 pt-1">{wispbyteNotice}</div>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-2 shrink-0">
              <button
                type="button"
                onClick={handleCheckUpdate}
                disabled={checkingUpdate}
                className="px-4 py-2 rounded-full glass-interactive text-xs text-slate-100 hover:text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap disabled:opacity-50"
              >
                <RefreshCw className={`w-3.5 h-3.5 ${checkingUpdate ? 'animate-spin' : ''}`} />
                <span>{checkingUpdate ? 'Memeriksa...' : 'Cek Pembaruan'}</span>
              </button>
              {backendUpdate.needsUpdate && (
                <button
                  type="button"
                  onClick={handleAckUpdate}
                  disabled={ackingUpdate}
                  className="px-4 py-2 rounded-full glass-interactive text-xs text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap disabled:opacity-50"
                >
                  <Check className="w-3.5 h-3.5 text-emerald-300" />
                  <span>{ackingUpdate ? 'Menyimpan...' : 'Tandai Sudah Diupload'}</span>
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      <div className="glass-panel rounded-3xl p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-base font-semibold text-white">NEXUS-REMOTE Complete Project Source</h2>
          <p className="text-xs text-slate-300/80 mt-1">
            Paket Wispbyte otomatis hanya menyertakan file backend/website yang berubah sejak sinkronisasi terakhir agar tidak perlu mengunggah ulang file yang sama.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2.5 shrink-0 max-w-full">
          <button
            type="button"
            onClick={() => handleDownloadWispbyteZip(false)}
            disabled={downloadingWispbyte || (Boolean(backendUpdate?.lastExportedAt) && backendUpdate?.needsUpdate === false)}
            className="max-w-full px-4 py-2.5 rounded-full bg-gradient-to-r from-emerald-400/85 to-teal-500/85 hover:from-emerald-300 hover:to-teal-400 border border-white/40 shadow-[inset_0_1.5px_0_rgba(255,255,255,0.5)] text-xs font-medium text-white inline-flex items-center gap-2 cursor-pointer disabled:opacity-50"
          >
            <Download className="w-4 h-4 shrink-0" />
            <span className="truncate">
              {downloadingWispbyte
                ? 'Membuat ZIP...'
                : backendUpdate?.lastExportedAt
                  ? backendUpdate.needsUpdate
                    ? 'Unduh ZIP Update Wispbyte'
                    : 'Backend Sudah Terbaru'
                  : 'Unduh ZIP Wispbyte'}
            </span>
          </button>
          <button
            type="button"
            onClick={() => handleDownloadWispbyteZip(true)}
            disabled={downloadingWispbyte}
            className="px-4 py-2.5 rounded-full glass-interactive text-xs font-medium text-slate-100 hover:text-white inline-flex items-center gap-1.5 cursor-pointer whitespace-nowrap disabled:opacity-50"
          >
            <Download className="w-3.5 h-3.5 shrink-0" />
            <span>ZIP Lengkap</span>
          </button>
          <button
            type="button"
            onClick={handleDownloadZip}
            disabled={downloading}
            className="max-w-full px-4 py-2.5 rounded-full bg-gradient-to-r from-cyan-400/90 to-blue-600/90 hover:from-cyan-300 hover:to-blue-500 border border-white/40 shadow-[inset_0_1.5px_0_rgba(255,255,255,0.5)] text-xs font-medium text-white inline-flex items-center gap-2 cursor-pointer disabled:opacity-50"
          >
            <Download className="w-4 h-4 shrink-0" />
            <span className="truncate">{downloading ? 'Packaging ZIP...' : 'Download NEXUS-REMOTE.zip'}</span>
          </button>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:col-span-4 glass-panel rounded-3xl p-4 max-h-[640px] overflow-y-auto">
          <div className="text-xs font-semibold text-slate-200 px-2 pb-2 border-b border-white/12 mb-2">
            /NEXUS-REMOTE
          </div>
          {tree.length === 0 ? (
            <div className="p-4 text-xs text-slate-400">Loading repository tree...</div>
          ) : (
            renderNodes(tree)
          )}
        </div>

        <div className="lg:col-span-8 glass-panel rounded-3xl overflow-hidden flex flex-col max-h-[640px]">
          <div className="px-4 py-3 border-b border-white/12 flex items-center justify-between gap-3 bg-slate-950/35">
            <span className="text-xs font-mono text-slate-200 truncate">
              {selectedPath ? `NEXUS-REMOTE/${selectedPath}` : 'Select a file to inspect its source'}
            </span>
            {selectedPath && (
              <button
                type="button"
                onClick={() => {
                  navigator.clipboard.writeText(fileContent);
                  setCopied(true);
                  setTimeout(() => setCopied(false), 1800);
                }}
                className="px-3 py-1 rounded-full glass-interactive text-[11px] text-slate-100 inline-flex items-center gap-1 cursor-pointer shrink-0 whitespace-nowrap"
              >
                {copied ? <Check className="w-3.5 h-3.5 text-emerald-300" /> : <Copy className="w-3.5 h-3.5" />}
                <span>{copied ? 'Copied' : 'Copy'}</span>
              </button>
            )}
          </div>
          <div className="p-4 overflow-auto flex-1 bg-slate-950/30">
            {loadingFile ? (
              <div className="text-xs text-slate-400">Loading source...</div>
            ) : selectedPath ? (
              <pre className="text-xs font-mono text-slate-200 leading-relaxed whitespace-pre-wrap break-words">
                {fileContent}
              </pre>
            ) : (
              <div className="py-16 text-center text-xs text-slate-400">
                Choose any Kotlin, Gradle, SQL, Dockerfile, or Markdown guide from the left tree.
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
