import { useEffect, useRef, useState, type PointerEvent } from 'react';
import { Dialog } from '../../../components/ui';
import floors from './sanyuan.json';
import './floor-plan.css';

const viewBox = { x: -1.24, y: -3.57, width: 42.92, height: 94.45 };
const maxZoom = 14;
const initialView = { x: 0, y: 0, zoom: 1 };

type Point = { x: number; y: number };
type View = Point & { zoom: number };
type Floor = (typeof floors)[number];

const floorBounds = floors.map(({ outline, offset }) => {
  const points = outline.split(' ').map((pair) => pair.split(',').map(Number));
  const xs = points.map(([x]) => x + offset[0] - viewBox.x - viewBox.width / 2);
  const ys = points.map(([, y]) => y + offset[1] - viewBox.y - viewBox.height / 2);
  return {
    left: Math.min(...xs),
    right: Math.max(...xs),
    top: Math.min(...ys),
    bottom: Math.max(...ys),
  };
});

function clamp(value: number, min: number, max: number) {
  return Math.max(min, Math.min(max, value));
}

function constrain(view: View, { width, height }: DOMRect, floorIndex: number): View {
  const scale = Math.min(width / viewBox.width, height / viewBox.height) * view.zoom;
  const { left, right, top, bottom } = floorBounds[floorIndex];
  return {
    x: clamp(
      view.x,
      Math.min(0, width / 2 - right * scale),
      Math.max(0, -width / 2 - left * scale),
    ),
    y: clamp(
      view.y,
      Math.min(0, height / 2 - bottom * scale),
      Math.max(0, -height / 2 - top * scale),
    ),
    zoom: view.zoom,
  };
}

function midpoint(a: Point, b: Point): Point {
  return { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 };
}

function moveView(
  view: View,
  rect: DOMRect,
  floorIndex: number,
  from: Point,
  to: Point,
  factor = 1,
): View {
  const zoom = clamp(view.zoom * factor, 1, maxZoom);
  const ratio = zoom / view.zoom;
  const centerX = rect.left + rect.width / 2;
  const centerY = rect.top + rect.height / 2;
  return constrain(
    {
      x: to.x - centerX - (from.x - centerX - view.x) * ratio,
      y: to.y - centerY - (from.y - centerY - view.y) * ratio,
      zoom,
    },
    rect,
    floorIndex,
  );
}

function FloorPlan({ floor, view }: { floor: Floor; view: View }) {
  return (
    <svg
      className="indoor-map-svg"
      viewBox={`${viewBox.x} ${viewBox.y} ${viewBox.width} ${viewBox.height}`}
      role="img"
      aria-label={`三元楼${floor.label}室内示意图`}
      style={{ transform: `translate(${view.x}px, ${view.y}px) scale(${view.zoom})` }}
    >
      <g transform={`translate(${floor.offset.join(' ')})`}>
        <polygon className="indoor-map-outline" points={floor.outline} />
        {floor.corridors.map(({ name, points }) => (
          <polygon key={name} className="indoor-map-corridor" points={points}>
            <title>{name}</title>
          </polygon>
        ))}
        {floor.rooms.map(({ id, name, kind, points }) => (
          <polygon key={id} className="indoor-map-room" data-kind={kind} points={points}>
            <title>{name}</title>
          </polygon>
        ))}
        <g
          className="indoor-map-labels"
          aria-hidden="true"
          textAnchor="middle"
          dominantBaseline="central"
        >
          {floor.rooms.map(({ id, label: { x, y, size, lines, lineHeight } }) => (
            <text key={id} x={x} y={y} fontSize={size}>
              {lines.map((line, row) => (
                <tspan key={row} x={x} dy={row === 0 ? 0 : lineHeight}>
                  {line}
                </tspan>
              ))}
            </text>
          ))}
        </g>
      </g>
      <text className="indoor-map-north" x="39" y="0" textAnchor="middle" aria-hidden="true">
        ↑ N
      </text>
    </svg>
  );
}

export function SanyuanIndoorMap({ onClose }: { onClose: () => void }) {
  const [floorIndex, setFloorIndex] = useState(0);
  const [view, setView] = useState(initialView);
  const tabs = useRef<(HTMLButtonElement | null)[]>([]);
  const stage = useRef<HTMLDivElement>(null);
  const pointers = useRef(new Map<number, Point>());
  const currentFloor = useRef(0);
  const floor = floors[floorIndex];

  function selectFloor(index: number, focus = false) {
    currentFloor.current = index;
    setFloorIndex(index);
    const rect = stage.current!.getBoundingClientRect();
    setView((current) => constrain(current, rect, index));
    if (focus) tabs.current[index]?.focus();
  }

  useEffect(() => {
    const el = stage.current!;
    const dialog = el.closest('dialog')!;
    function onKeyDown(event: KeyboardEvent) {
      if (event.altKey || event.ctrlKey || event.metaKey || event.isComposing) return;
      const index = floors.findIndex((entry) => entry.number === event.key);
      if (index < 0) return;
      event.preventDefault();
      selectFloor(index, true);
    }
    function onWheel(event: WheelEvent) {
      if (event.deltaY === 0) return;
      event.preventDefault();
      const rect = el.getBoundingClientRect();
      const point = { x: event.clientX, y: event.clientY };
      const step = event.deltaMode === 1 ? 0.05 : event.deltaMode === 2 ? 0.32 : 0.0016;
      const index = currentFloor.current;
      setView((current) =>
        moveView(current, rect, index, point, point, Math.exp(-event.deltaY * step)),
      );
    }
    const resize = new ResizeObserver(() => {
      const rect = el.getBoundingClientRect();
      const index = currentFloor.current;
      setView((current) => constrain(current, rect, index));
    });
    resize.observe(el);
    dialog.addEventListener('keydown', onKeyDown);
    el.addEventListener('wheel', onWheel, { passive: false });
    return () => {
      resize.disconnect();
      dialog.removeEventListener('keydown', onKeyDown);
      el.removeEventListener('wheel', onWheel);
    };
  }, []);

  function zoomBy(factor: number) {
    const rect = stage.current!.getBoundingClientRect();
    const center = { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 };
    setView((current) => moveView(current, rect, floorIndex, center, center, factor));
  }

  function startGesture(event: PointerEvent<HTMLDivElement>) {
    if (event.button !== 0 || pointers.current.size >= 2) return;
    event.currentTarget.setPointerCapture(event.pointerId);
    pointers.current.set(event.pointerId, { x: event.clientX, y: event.clientY });
  }

  function moveGesture(event: PointerEvent<HTMLDivElement>) {
    const previous = pointers.current.get(event.pointerId);
    if (!previous) return;
    const next = { x: event.clientX, y: event.clientY };
    pointers.current.set(event.pointerId, next);
    const rect = event.currentTarget.getBoundingClientRect();
    const other = [...pointers.current].find(([id]) => id !== event.pointerId)?.[1];
    if (other) {
      const before = Math.hypot(previous.x - other.x, previous.y - other.y);
      const after = Math.hypot(next.x - other.x, next.y - other.y);
      if (before < 1 || after < 1) return;
      const from = midpoint(previous, other);
      const to = midpoint(next, other);
      setView((current) => moveView(current, rect, floorIndex, from, to, after / before));
    } else {
      setView((current) => moveView(current, rect, floorIndex, previous, next));
    }
  }

  function endGesture(event: PointerEvent<HTMLDivElement>) {
    pointers.current.delete(event.pointerId);
  }

  return (
    <Dialog title="三元楼室内地图" className="dialog--wide indoor-map" onClose={onClose}>
      <div className="indoor-map-toolbar">
        <div className="indoor-map-floors" role="tablist" aria-label="楼层">
          {floors.map((entry, index) => (
            <button
              key={entry.number}
              id={`sanyuan-tab-${entry.number}`}
              ref={(el) => {
                tabs.current[index] = el;
              }}
              type="button"
              role="tab"
              aria-selected={floorIndex === index}
              aria-controls={`sanyuan-panel-${entry.number}`}
              tabIndex={floorIndex === index ? 0 : -1}
              className="btn btn--sm"
              onClick={() => selectFloor(index)}
              onKeyDown={(event) => {
                let next: number;
                switch (event.key) {
                  case 'ArrowLeft':
                    next = (index + floors.length - 1) % floors.length;
                    break;
                  case 'ArrowRight':
                    next = (index + 1) % floors.length;
                    break;
                  case 'Home':
                    next = 0;
                    break;
                  case 'End':
                    next = floors.length - 1;
                    break;
                  default:
                    return;
                }
                event.preventDefault();
                selectFloor(next, true);
              }}
            >
              {entry.number}F
            </button>
          ))}
        </div>
        <div className="indoor-map-zoom" role="group" aria-label="视图">
          <button
            type="button"
            className="btn btn--sm"
            aria-label="缩小"
            disabled={view.zoom === 1}
            onClick={() => zoomBy(1 / 1.5)}
          >
            −
          </button>
          <button
            type="button"
            className="btn btn--sm"
            aria-label="放大"
            disabled={view.zoom === maxZoom}
            onClick={() => zoomBy(1.5)}
          >
            +
          </button>
          <button type="button" className="btn btn--sm" onClick={() => setView(initialView)}>
            重置视图
          </button>
        </div>
      </div>
      <div
        className="indoor-map-stage"
        ref={stage}
        onPointerDown={startGesture}
        onPointerMove={moveGesture}
        onPointerUp={endGesture}
        onPointerCancel={endGesture}
        onLostPointerCapture={endGesture}
        onDoubleClick={() => setView(initialView)}
      >
        {floors.map((entry) => (
          <div
            key={entry.number}
            id={`sanyuan-panel-${entry.number}`}
            role="tabpanel"
            aria-labelledby={`sanyuan-tab-${entry.number}`}
            hidden={entry !== floor}
            className="indoor-map-panel"
          >
            {entry === floor && <FloorPlan floor={floor} view={view} />}
          </div>
        ))}
      </div>
      <p className="indoor-map-note">示意平面图，未标定比例。</p>
    </Dialog>
  );
}
