import type { RebalanceRequest, Strategy } from '../api/types';

export interface RebalanceForm {
  strategy: Strategy;
  sourceQueueId: string;
  targetQueueId: string;
  queueIds: string[];
  count: string;
  state: string;
  notes: string;
}

export const STRATEGIES: Record<Strategy, string> = {
  SKILL_RELAXATION: 'Moves the excess over the policy trigger to the policy’s generalist queue.',
  OVERFLOW_SPILLOVER: 'Moves the excess over the source’s threshold to the target.',
  LEAST_LOADED: 'Evens out the depths of interchangeable queues.',
  MANUAL_TRANSFER: 'Moves up to the given number of items.',
};

/** Only the inputs of the chosen strategy (003 FR-6), whatever was entered for another one before. */
export function toRequest(form: RebalanceForm): RebalanceRequest {
  const { strategy, sourceQueueId, targetQueueId, queueIds } = form;
  const notes = form.notes.trim() ? { notes: form.notes.trim() } : {};
  switch (strategy) {
    case 'SKILL_RELAXATION':
      return { strategy, sourceQueueId, ...notes };
    case 'OVERFLOW_SPILLOVER':
      return { strategy, sourceQueueId, targetQueueId, ...notes };
    case 'LEAST_LOADED':
      return { strategy, queueIds, ...notes };
    case 'MANUAL_TRANSFER': {
      const state = form.state ? { state: form.state } : {};
      return { strategy, sourceQueueId, targetQueueId, count: Number(form.count), ...state, ...notes };
    }
  }
}
