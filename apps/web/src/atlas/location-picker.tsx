import { MapPin, MapPinned, Search } from "lucide-react";
import { useEffect, useLayoutEffect, useRef, useState } from "react";

import { Button } from "@claude-privacy/ui/components/button";
import { Input } from "@claude-privacy/ui/components/input";

import {
  cities,
  cityAt,
  countries,
  loadTerrain,
  validPoint,
  type Point,
  type Terrain,
} from "./atlas";
import { OfflineMap } from "./offline-map";

import "./location-picker.css";

function MapDialog({
  initial,
  terrain,
  onCancel,
  onConfirm,
}: {
  initial: Point;
  terrain: Terrain | null | undefined;
  onCancel: () => void;
  onConfirm: (point: Point) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [point, setPoint] = useState(initial);
  const selected = cityAt(point);
  const [country, setCountry] = useState(selected?.country ?? "");
  const [query, setQuery] = useState("");
  const [pendingCity, setPendingCity] = useState(false);
  const search = query.trim().toLowerCase();
  const choices = cities.filter(
    (item) =>
      item.country === country &&
      (!search || item.name.includes(search) || item.english.toLowerCase().includes(search)),
  );
  useLayoutEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => element?.close();
  }, []);

  function pick(next: Point) {
    setPendingCity(false);
    setPoint(next);
    setQuery("");
  }

  return (
    <dialog
      ref={dialog}
      aria-labelledby="pick-title"
      className="location-dialog"
      onCancel={onCancel}
    >
      <div className="grid gap-3">
        <h3 id="pick-title" className="flex items-center gap-2 text-lg font-semibold">
          <MapPinned className="text-primary size-5" />
          地图选点
        </h3>
        <div className="grid grid-cols-2 gap-2">
          <label className="grid min-w-0 gap-1 text-sm">
            国家或地区
            <select
              aria-label="国家或地区"
              className="border-input bg-background border px-2"
              value={country}
              onChange={(event) => {
                setCountry(event.target.value);
                setPendingCity(true);
                setQuery("");
              }}
            >
              <option value="">选择地区</option>
              {countries.map(([code, name]) => (
                <option key={code} value={code}>
                  {name}
                </option>
              ))}
            </select>
          </label>
          <label className="grid min-w-0 gap-1 text-sm">
            城市
            <select
              aria-label="城市"
              className="border-input bg-background border px-2"
              disabled={!country || !choices.length}
              value={pendingCity || search ? "" : (selected?.id ?? "")}
              onChange={(event) => {
                const city = choices.find((item) => item.id === event.target.value);
                if (city) pick({ latitude: city.latitude, longitude: city.longitude });
              }}
            >
              <option value="" disabled>
                {country && !choices.length
                  ? "无匹配城市"
                  : !pendingCity && !selected && !search
                    ? "地图自选"
                    : "选择城市"}
              </option>
              {choices.map((city) => (
                <option key={city.id} value={city.id}>
                  {city.name}
                </option>
              ))}
            </select>
          </label>
        </div>
        <div className="relative">
          <Search className="text-muted-foreground pointer-events-none absolute top-3 left-3 size-4" />
          <Input
            type="search"
            className="pl-9"
            aria-label="筛选城市"
            placeholder={country ? "输入中文或英文筛选城市" : "请先选择国家或地区"}
            value={query}
            disabled={!country}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                event.preventDefault();
                event.currentTarget.blur();
              }
            }}
            onChange={(event) => {
              setQuery(event.target.value);
              setPendingCity(true);
            }}
          />
        </div>
        {search && (
          <div className="flex flex-wrap gap-1.5" aria-label="城市匹配结果">
            {choices.slice(0, 3).map((city) => (
              <Button
                key={city.id}
                type="button"
                className="max-w-full"
                size="sm"
                variant="secondary"
                onClick={() => pick({ latitude: city.latitude, longitude: city.longitude })}
              >
                <span className="truncate">{city.name}</span>
              </Button>
            ))}
            <span role="status" className="text-muted-foreground self-center text-xs">
              {choices.length ? `匹配 ${choices.length} 个城市` : "未找到城市，试试其他名称"}
            </span>
          </div>
        )}
        {terrain ? (
          <OfflineMap terrain={terrain} selection={point} onPick={pick} />
        ) : (
          <p role="status" className="text-muted-foreground py-6 text-center text-sm">
            {terrain === null ? "底图加载失败，仍可选择城市或返回手动输入。" : "正在读取离线地图…"}
          </p>
        )}
        <div className="grid gap-1">
          <output className="flex items-center gap-1.5 text-sm font-medium tabular-nums">
            <MapPin className="text-primary size-4" />
            {pendingCity
              ? "请选择城市或在地图上点选"
              : point.latitude.toFixed(5) + ", " + point.longitude.toFixed(5)}
          </output>
          <p className="text-muted-foreground text-xs leading-relaxed">
            轻点选取位置，双指缩放地图。确认后开启模拟定位，保存保护设置后生效。时区和语言保持不变。
          </p>
        </div>
        <div className="flex items-center justify-end gap-2">
          <Button type="button" variant="ghost" onClick={onCancel}>
            取消
          </Button>
          <Button
            type="button"
            disabled={pendingCity}
            onClick={() => onConfirm({ latitude: point.latitude, longitude: point.longitude })}
          >
            使用此位置
          </Button>
        </div>
      </div>
    </dialog>
  );
}

export default function LocationPicker({
  point,
  disabled,
  onChange,
}: {
  point: Point;
  disabled: boolean;
  onChange: (point: Point) => void;
}) {
  const [open, setOpen] = useState(false);
  const [terrain, setTerrain] = useState<Terrain | null>();
  useEffect(() => {
    let active = true;
    void loadTerrain().then(
      (data) => {
        if (active) setTerrain(data);
      },
      () => {
        if (active) setTerrain(null);
      },
    );
    return () => {
      active = false;
    };
  }, []);
  const city = cityAt(point);
  return (
    <>
      <Button
        type="button"
        variant="secondary"
        className="location-trigger"
        aria-haspopup="dialog"
        aria-label="地图选点"
        disabled={disabled}
        onClick={() => setOpen(true)}
      >
        <MapPinned className="size-5" />
        地图选点
        <span className="ml-auto truncate text-sm font-normal">
          {city ? city.region + " · " + city.name : "自定义坐标"}
        </span>
      </Button>
      {open && (
        <MapDialog
          initial={validPoint(point) ? point : { latitude: 0, longitude: 0 }}
          terrain={terrain}
          onCancel={() => setOpen(false)}
          onConfirm={(next) => {
            onChange(next);
            setOpen(false);
          }}
        />
      )}
    </>
  );
}
