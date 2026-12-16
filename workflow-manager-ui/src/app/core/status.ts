import { PhaseStatus, RunStatus, WorkflowStatus } from './models';
import { IconName } from '../shared/icon.component';

export type Tone = 'slate' | 'accent' | 'blue' | 'amber' | 'green' | 'orange' | 'red';

export interface StatusMeta {
  label: string;
  tone: Tone;
  icon: IconName;
}

export const PHASE_STATUS: Record<PhaseStatus, StatusMeta> = {
  locked: { label: 'Locked', tone: 'slate', icon: 'lock' },
  ready: { label: 'Ready', tone: 'accent', icon: 'play' },
  running: { label: 'Running', tone: 'blue', icon: 'spinner' },
  awaiting_approval: { label: 'Awaiting approval', tone: 'amber', icon: 'clock' },
  approved: { label: 'Approved', tone: 'green', icon: 'check' },
  changes_requested: { label: 'Changes requested', tone: 'orange', icon: 'rotate' },
  failed: { label: 'Failed', tone: 'red', icon: 'x' },
};

export const RUN_STATUS: Record<RunStatus, StatusMeta> = {
  running: { label: 'Running', tone: 'blue', icon: 'spinner' },
  succeeded: { label: 'Succeeded', tone: 'green', icon: 'check' },
  failed: { label: 'Failed', tone: 'red', icon: 'x' },
  cancelled: { label: 'Cancelled', tone: 'slate', icon: 'stop' },
};

export const WORKFLOW_STATUS: Record<WorkflowStatus, StatusMeta> = {
  in_progress: { label: 'In progress', tone: 'blue', icon: 'activity' },
  completed: { label: 'Completed', tone: 'green', icon: 'check' },
  queued: { label: 'Queued', tone: 'slate', icon: 'clock' },
};

export function statusMeta(status: string | null | undefined): StatusMeta {
  if (!status) return { label: 'Unknown', tone: 'slate', icon: 'info' };
  return (
    (PHASE_STATUS as Record<string, StatusMeta>)[status] ??
    (RUN_STATUS as Record<string, StatusMeta>)[status] ??
    (WORKFLOW_STATUS as Record<string, StatusMeta>)[status] ?? {
      label: status.replace(/_/g, ' '),
      tone: 'slate',
      icon: 'info',
    }
  );
}

/** Phases where the owner persona may trigger an agent. */
export const RUNNABLE: PhaseStatus[] = ['ready', 'changes_requested', 'failed'];
