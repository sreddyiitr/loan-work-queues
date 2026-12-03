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
