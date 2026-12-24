import React from 'react';

/** Campos que o servidor recusou (422 com errors[]), com o nome que a tela mostra (B85). */
export const CamposRecusados: React.FC<{ erros: Record<string, string>; rotulos: Record<string, string> }> = ({ erros, rotulos }) => {
  const campos = Object.entries(erros);
  if (campos.length === 0) return null;
  return (
    <ul className="p-3 bg-red-50 border border-red-200 text-red-700 text-xs rounded-lg list-disc list-inside space-y-0.5">
      {campos.map(([campo, motivo]) => (
        <li key={campo}>{`${rotulos[campo] ?? campo}: ${motivo}`}</li>
      ))}
    </ul>
  );
};
