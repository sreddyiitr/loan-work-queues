import type { Definition } from '../rules/predicate';

/** Shapes of the backend's JSON. Optional dates and names are null, not missing. */

export interface QueueMetrics {
  queueId: string;
  name: string;
  priority: number;
  ready: number;
  inProgress: number;
  completed: number;
  relaxed: number;
  maxDepthThreshold: number;
  spike: boolean;
  eligibleAgents: number;
  eligibleByGeography: Record<string, number>;
  eligibleBySkill: Record<string, number>;
}

export interface QueueInput {
  name: string;
  queueType: string;
  priority: number;
  status: string;
  effectiveStartAt: string | null;
  effectiveEndAt: string | null;
  maxDepthThreshold: number;
  allowedAgentGeographies: string[];
  requiredSkills: string[];
  relaxable: boolean;
}

export interface Queue extends QueueInput {
  id: string;
  system: boolean;
  updatedBy: string;
}

export interface Agent {
  id: string;
  agentCode: string;
  fullName: string;
  geography: string;
  certifiedSkills: string[];
  active: boolean;
}

export interface RuleInput {
  name: string;
  evaluationOrder: number;
  queueId: string | null;
  active: boolean;
  effectiveStartAt: string | null;
  effectiveEndAt: string | null;
  definition: Definition;
}

export interface Rule extends RuleInput {
  id: string;
  /** Null means the rule closes the application. */
  queueName: string | null;
  isProtected: boolean;
  isLocked: boolean;
  updatedBy: string;
}

export interface Simulation {
  facts: {
    state: string | null;
    appStatus: string | null;
    openTasks: string[];
    loanAmount: number | null;
    customerCountry: string | null;
  };
  /** Null if no rule matched. */
  matchedRule: string | null;
  /** Null if the application would be closed. */
  targetQueue: string | null;
  trace: { ruleId: string | null; ruleName: string; evaluationOrder: number; outcome: string }[];
}

export type Strategy = 'SKILL_RELAXATION' | 'OVERFLOW_SPILLOVER' | 'LEAST_LOADED' | 'MANUAL_TRANSFER';

/** Each strategy takes only some of the inputs; the backend refuses the others. */
export interface RebalanceRequest {
  strategy: Strategy;
  sourceQueueId?: string;
  targetQueueId?: string;
  queueIds?: string[];
  count?: number;
  state?: string;
  notes?: string;
}

export interface RebalanceResult {
  runId: string | null;
  dryRun: boolean;
  movedCount: number;
  moves: { sourceId: string; targetId: string; count: number }[];
  depths: { queueId: string; queueName: string; before: number; after: number }[];
}

export interface RebalanceLogEntry {
  id: string;
  runId: string;
  strategy: Strategy;
  /** Both null for a LEAST_LOADED run that moved nothing. */
  sourceQueue: string | null;
  targetQueue: string | null;
  movedCount: number;
  triggeredBy: string;
  notes: string | null;
  createdAt: string;
}

export interface PolicyInput {
  sourceQueueId: string;
  fallbackQueueId: string;
  allowedGeographies: string[];
  triggerDepthThreshold: number;
  active: boolean;
}

export interface Policy extends PolicyInput {
  id: string;
}
