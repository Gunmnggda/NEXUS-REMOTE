import React, { useEffect, useState } from 'react';
import { Check, ChevronDown, ChevronRight, Copy, Download, FileCode2, Folder, FolderOpen } from 'lucide-react';
import type { ProjectTreeNode } from '../types/nexus';

interface ProjectBlueprintViewProps {
  token: string;
}

export const ProjectBlueprintView: React.FC<ProjectBlueprintViewProps> = ({ token }) => {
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

  const handleDownloadWispbyteZip = async () => {
    setDownloadingWispbyte(true);
    try {
      const res = await fetch('/api/project/download-wispbyte-zip', {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (!res.ok) return;
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'nexus-wispbyte-deploy.zip';
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } finally {
      setDownloadingWispbyte(false);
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
      <div className="glass-panel rounded-2xl p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-base font-semibold text-white">NEXUS-REMOTE Complete Project Source</h2>
          <p className="text-xs text-slate-400 mt-1">
            Browse all native Kotlin Jetpack Compose modules, Gradle configs, AccessibilityService, DevicePolicyManager, Node.js backend, PostgreSQL schema, Docker deployment, and GitHub Actions APK workflows.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2.5 shrink-0">
          <button
            type="button"
            onClick={handleDownloadWispbyteZip}
            disabled={downloadingWispbyte}
            className="px-4 py-2.5 rounded-xl bg-gradient-to-r from-emerald-600 to-teal-600 hover:from-emerald-500 hover:to-teal-500 text-xs font-medium text-white inline-flex items-center gap-2 cursor-pointer whitespace-nowrap disabled:opacity-50"
          >
            <Download className="w-4 h-4" />
            <span>{downloadingWispbyte ? 'Membuat ZIP...' : 'Unduh ZIP Wispbyte (index.js)'}</span>
          </button>
          <button
            type="button"
            onClick={handleDownloadZip}
            disabled={downloading}
            className="px-4 py-2.5 rounded-xl bg-gradient-to-r from-blue-600 to-cyan-600 hover:from-blue-500 hover:to-cyan-500 text-xs font-medium text-white inline-flex items-center gap-2 cursor-pointer whitespace-nowrap disabled:opacity-50"
          >
            <Download className="w-4 h-4" />
            <span>{downloading ? 'Packaging ZIP...' : 'Download NEXUS-REMOTE.zip'}</span>
          </button>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:col-span-4 glass-panel rounded-2xl p-4 max-h-[640px] overflow-y-auto">
          <div className="text-xs font-semibold text-slate-300 px-2 pb-2 border-b border-white/10 mb-2">
            /NEXUS-REMOTE
          </div>
          {tree.length === 0 ? (
            <div className="p-4 text-xs text-slate-400">Loading repository tree...</div>
          ) : (
            renderNodes(tree)
          )}
        </div>

        <div className="lg:col-span-8 glass-panel rounded-2xl overflow-hidden flex flex-col max-h-[640px]">
          <div className="px-4 py-3 border-b border-white/10 flex items-center justify-between gap-3 bg-slate-950/50">
            <span className="text-xs font-mono text-slate-300 truncate">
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
                className="px-2.5 py-1 rounded-lg glass-interactive text-[11px] text-slate-200 inline-flex items-center gap-1 cursor-pointer shrink-0"
              >
                {copied ? <Check className="w-3.5 h-3.5 text-emerald-300" /> : <Copy className="w-3.5 h-3.5" />}
                <span>{copied ? 'Copied' : 'Copy'}</span>
              </button>
            )}
          </div>
          <div className="p-4 overflow-auto flex-1 bg-slate-950/40">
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
