import { ArrowDownToLine, RefreshCw } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";

import { Button } from "@claude-privacy/ui/components/button";

import { ModeToggle } from "#src/components/mode-toggle.tsx";
import { downloadUpdate } from "#src/module-bridge.ts";
import { checkModuleUpdate, installedModuleVersion } from "#src/module-update.ts";

export function Header() {
  const [checking, setChecking] = useState(false);
  const [available, setAvailable] = useState<string | null>(null);

  async function update() {
    setChecking(true);
    try {
      if (available) {
        await downloadUpdate(available);
      } else {
        const version = await checkModuleUpdate();
        setAvailable(version);
        if (version === null) toast.success("已是最新版本");
      }
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "更新检查失败");
    } finally {
      setChecking(false);
    }
  }

  return (
    <header className="manager-header">
      <div className="manager-body flex items-center justify-between gap-2">
        <div className="flex min-w-0 flex-wrap items-center gap-x-2">
          <span className="text-[1.35rem] font-semibold tracking-tight">Claude Hook</span>
          <span className="text-muted-foreground text-xs tabular-nums">
            {installedModuleVersion}
          </span>
        </div>
        <div className="flex shrink-0 items-center gap-1">
          <ModeToggle />
          <Button
            className="text-primary min-h-10 shrink-0"
            variant="ghost"
            size="sm"
            disabled={checking}
            onClick={() => void update()}
          >
            {available ? (
              <ArrowDownToLine />
            ) : (
              <RefreshCw className={checking ? "motion-safe:animate-spin" : ""} />
            )}
            <span className={available ? "" : "update-label"}>
              {checking
                ? available
                  ? "正在打开…"
                  : "正在检查…"
                : available
                  ? "下载 v" + available
                  : "检查更新"}
            </span>
          </Button>
        </div>
      </div>
    </header>
  );
}
