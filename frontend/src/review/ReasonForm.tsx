import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';

interface Props {
  button: string;
  /** Must do the work only once for the same key. */
  onSend: (reason: string, key: string) => Promise<void>;
  onDone?: () => void;
}

/** Grading again always needs a reason. It goes into the audit log. */
export function ReasonForm({ button, onSend, onDone }: Props) {
  const queryClient = useQueryClient();
  const [reason, setReason] = useState('');
  const key = useRef(crypto.randomUUID());
  const send = useMutation({
    mutationFn: () => onSend(reason.trim(), key.current),
    onSuccess: () => {
      key.current = crypto.randomUUID();
      setReason('');
      onDone?.();
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['review'] }),
  });
  return (
    <form
      className="reason"
      onSubmit={(e) => {
        e.preventDefault();
        send.mutate();
      }}
    >
      <label>
        Reason{' '}
        <input
          value={reason}
          maxLength={500}
          placeholder="for example: a hidden test was wrong"
          onChange={(e) => {
            setReason(e.target.value);
            key.current = crypto.randomUUID(); // another request
          }}
        />
      </label>
      <button type="submit" className="primary" disabled={send.isPending || reason.trim() === ''}>
        {send.isPending ? 'Sending…' : button}
      </button>
      {send.isError && (
        <p role="alert" className="file-error">
          {send.error.message}
        </p>
      )}
      {send.isSuccess && <p role="status">The submissions are graded again now.</p>}
    </form>
  );
}
