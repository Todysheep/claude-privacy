import { House, ScrollText, ShieldCheck, Smartphone } from "lucide-react";
import { useEffect, useState } from "react";

const panels = [
  { id: "overview", title: "首页", icon: House },
  { id: "protection", title: "保护", icon: ShieldCheck },
  { id: "ledger", title: "台账", icon: ScrollText },
  { id: "device", title: "设备", icon: Smartphone },
] as const;

export function showPanel(id: string) {
  const panel = document.getElementById(id);
  if (!panel) return;
  panel.focus({ preventScroll: true });
  panel.scrollIntoView({
    behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "instant" : "smooth",
    block: "start",
  });
}

export function ManagerNavigation() {
  const [active, setActive] = useState<string>("overview");
  useEffect(() => {
    const sections = panels.map(({ id }) => document.getElementById(id));
    const track = () => {
      const current = sections.findLast(
        (section) => section && section.getBoundingClientRect().top <= 120,
      );
      setActive(current?.id ?? "overview");
    };
    track();
    window.addEventListener("scroll", track, { passive: true });
    window.addEventListener("resize", track);
    return () => {
      window.removeEventListener("scroll", track);
      window.removeEventListener("resize", track);
    };
  }, []);
  return (
    <nav className="manager-nav" aria-label="面板导航">
      {panels.map(({ id, title, icon: Icon }) => (
        <button
          key={id}
          type="button"
          aria-controls={id}
          aria-current={active === id ? "location" : undefined}
          onClick={() => showPanel(id)}
        >
          <span>
            <Icon aria-hidden="true" size={22} />
          </span>
          {title}
        </button>
      ))}
    </nav>
  );
}
