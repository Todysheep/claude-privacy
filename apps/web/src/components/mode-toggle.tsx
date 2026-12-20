import { Check, LayoutDashboard, List, Palette } from "lucide-react";
import { useTheme } from "next-themes";
import { useLayoutEffect, useRef, useState } from "react";

import { Button } from "@claude-privacy/ui/components/button";

const layouts = [
  { id: "material", label: "圆润", icon: LayoutDashboard },
  { id: "compact", label: "轻简", icon: List },
] as const;
const colors = [
  { id: "blue", label: "湖蓝" },
  { id: "green", label: "松绿" },
  { id: "purple", label: "藤紫" },
  { id: "rose", label: "玫红" },
  { id: "amber", label: "琥珀" },
  { id: "slate", label: "石墨" },
] as const;
const modes = [
  { id: "system", label: "跟随系统" },
  { id: "light", label: "浅色" },
  { id: "dark", label: "深色" },
];

function useAppearance(key: "layout" | "palette", options: typeof layouts | typeof colors) {
  const storageKey = "claudePrivacy." + key;
  const [value, setValue] = useState(() => {
    const saved = localStorage.getItem(storageKey);
    return options.find((option) => option.id === saved)?.id ?? options[0].id;
  });
  useLayoutEffect(() => {
    document.documentElement.dataset[key] = value;
  }, [key, value]);
  return [
    value,
    (next: (typeof options)[number]["id"]) => {
      localStorage.setItem(storageKey, next);
      setValue(next);
    },
  ] as const;
}

export function ModeToggle() {
  const dialog = useRef<HTMLDialogElement>(null);
  const { theme, setTheme } = useTheme();
  const [layout, setLayout] = useAppearance("layout", layouts);
  const [palette, setPalette] = useAppearance("palette", colors);
  return (
    <>
      <Button
        variant="ghost"
        size="icon"
        aria-label="外观设置"
        aria-haspopup="dialog"
        onClick={() => dialog.current?.showModal()}
      >
        <Palette className="size-5" />
      </Button>
      <dialog ref={dialog} className="appearance" aria-labelledby="appearance-title">
        <form method="dialog" className="grid gap-5">
          <h2 id="appearance-title" className="text-xl font-semibold">
            外观设置
          </h2>
          <fieldset>
            <legend>面板样式</legend>
            <div className="appearance-options">
              {layouts.map(({ id, label, icon: Icon }) => (
                <label key={id}>
                  <input
                    type="radio"
                    name="layout"
                    checked={layout === id}
                    onChange={() => setLayout(id)}
                  />
                  <Icon aria-hidden="true" size={18} />
                  {label}
                </label>
              ))}
            </div>
          </fieldset>
          <fieldset>
            <legend>主题色</legend>
            <div className="color-options">
              {colors.map(({ id, label }) => (
                <label key={id}>
                  <input
                    type="radio"
                    name="palette"
                    checked={palette === id}
                    onChange={() => setPalette(id)}
                  />
                  <span data-palette={id}>
                    {palette === id && <Check aria-hidden="true" size={18} />}
                  </span>
                  {label}
                </label>
              ))}
            </div>
          </fieldset>
          <fieldset>
            <legend>明暗模式</legend>
            <div className="appearance-options">
              {modes.map(({ id, label }) => (
                <label key={id}>
                  <input
                    type="radio"
                    name="theme"
                    checked={theme === id}
                    onChange={() => setTheme(id)}
                  />
                  {label}
                </label>
              ))}
            </div>
          </fieldset>
          <div className="flex items-center justify-between gap-2">
            <span className="text-muted-foreground text-xs">自动保存在本机</span>
            <Button type="submit" className="h-10 px-6">
              完成
            </Button>
          </div>
        </form>
      </dialog>
    </>
  );
}
