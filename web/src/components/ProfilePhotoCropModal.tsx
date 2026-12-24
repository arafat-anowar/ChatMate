import React, { useEffect, useRef, useState } from 'react';

interface ProfilePhotoCropModalProps {
  imageSrc: string;
  onCancel: () => void;
  onConfirm: (base64Jpeg: string) => void;
}

const CROP_SIZE = 280;

export const ProfilePhotoCropModal: React.FC<ProfilePhotoCropModalProps> = ({
  imageSrc,
  onCancel,
  onConfirm,
}) => {
  const [img, setImg] = useState<HTMLImageElement | null>(null);
  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const dragRef = useRef<{ startX: number; startY: number; origX: number; origY: number } | null>(null);

  useEffect(() => {
    const el = new Image();
    el.onload = () => setImg(el);
    el.src = imageSrc;
  }, [imageSrc]);

  const baseScale = img ? Math.max(CROP_SIZE / img.naturalWidth, CROP_SIZE / img.naturalHeight) : 1;

  const clampPan = (x: number, y: number, z: number) => {
    if (!img) return { x: 0, y: 0 };
    const maxX = Math.max(0, (img.naturalWidth * baseScale * z - CROP_SIZE) / 2);
    const maxY = Math.max(0, (img.naturalHeight * baseScale * z - CROP_SIZE) / 2);
    return {
      x: Math.max(-maxX, Math.min(maxX, x)),
      y: Math.max(-maxY, Math.min(maxY, y)),
    };
  };

  const handleSave = () => {
    if (!img) return;
    const totalScale = baseScale * zoom;
    const srcSize = Math.min(CROP_SIZE / totalScale, img.naturalWidth, img.naturalHeight);
    const cx = img.naturalWidth / 2 - pan.x / totalScale;
    const cy = img.naturalHeight / 2 - pan.y / totalScale;
    const sx = Math.max(0, Math.min(img.naturalWidth - srcSize, cx - srcSize / 2));
    const sy = Math.max(0, Math.min(img.naturalHeight - srcSize, cy - srcSize / 2));

    const canvas = document.createElement('canvas');
    canvas.width = 256;
    canvas.height = 256;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.drawImage(img, sx, sy, srcSize, srcSize, 0, 0, 256, 256);
    const dataUrl = canvas.toDataURL('image/jpeg', 0.82);
    onConfirm(dataUrl.split(',')[1]);
  };

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 100,
        background: '#000',
        display: 'flex',
        flexDirection: 'column',
      }}
    >
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          padding: '14px 18px',
          borderBottom: '1px solid var(--received)',
        }}
      >
        <button type="button" onClick={onCancel} style={{ color: 'var(--hint)', fontSize: '14px' }}>
          Cancel
        </button>
        <span style={{ fontWeight: 600, fontSize: '16px' }}>Crop &amp; zoom</span>
        <button
          type="button"
          onClick={() => {
            setZoom(1);
            setPan({ x: 0, y: 0 });
          }}
          style={{ color: 'var(--hint)', fontSize: '13px' }}
        >
          Reset
        </button>
      </div>

      <div
        style={{
          flex: 1,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          position: 'relative',
          overflow: 'hidden',
          touchAction: 'none',
          userSelect: 'none',
        }}
        onPointerDown={(e) => {
          dragRef.current = { startX: e.clientX, startY: e.clientY, origX: pan.x, origY: pan.y };
        }}
        onPointerMove={(e) => {
          if (!dragRef.current) return;
          const dx = e.clientX - dragRef.current.startX;
          const dy = e.clientY - dragRef.current.startY;
          setPan(clampPan(dragRef.current.origX + dx, dragRef.current.origY + dy, zoom));
        }}
        onPointerUp={() => {
          dragRef.current = null;
        }}
        onPointerLeave={() => {
          dragRef.current = null;
        }}
        onWheel={(e) => {
          const next = Math.max(1, Math.min(4, zoom - e.deltaY * 0.002));
          setZoom(next);
          setPan((p) => clampPan(p.x, p.y, next));
        }}
      >
        {img && (
          <img
            src={imageSrc}
            alt="Crop preview"
            draggable={false}
            style={{
              width: img.naturalWidth * baseScale,
              height: img.naturalHeight * baseScale,
              transform: `translate(${pan.x}px, ${pan.y}px) scale(${zoom})`,
              pointerEvents: 'none',
              maxWidth: 'none',
            }}
          />
        )}
        <div
          style={{
            position: 'absolute',
            width: CROP_SIZE,
            height: CROP_SIZE,
            borderRadius: '50%',
            border: '2px solid rgba(255,255,255,0.9)',
            boxShadow: '0 0 0 9999px rgba(0, 0, 0, 0.72)',
            pointerEvents: 'none',
          }}
        />
      </div>

      <div
        style={{
          padding: '16px 24px 24px',
          background: 'var(--bg)',
          borderTop: '1px solid var(--received)',
          display: 'flex',
          flexDirection: 'column',
          gap: '12px',
          maxWidth: '420px',
          width: '100%',
          margin: '0 auto',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
          <span style={{ fontSize: '12px', color: 'var(--hint)' }}>Zoom</span>
          <input
            type="range"
            min={1}
            max={4}
            step={0.01}
            value={zoom}
            onChange={(e) => {
              const next = parseFloat(e.target.value);
              setZoom(next);
              setPan((p) => clampPan(p.x, p.y, next));
            }}
            style={{ flex: 1, accentColor: 'var(--accent)' }}
          />
          <span style={{ fontSize: '12px', color: 'var(--hint)', width: '36px', textAlign: 'right' }}>
            {zoom.toFixed(1)}x
          </span>
        </div>

        <button
          type="button"
          onClick={handleSave}
          style={{
            width: '100%',
            height: '46px',
            borderRadius: '12px',
            background: 'var(--accent)',
            fontSize: '15px',
            fontWeight: 600,
          }}
        >
          Set profile photo
        </button>
      </div>
    </div>
  );
};
