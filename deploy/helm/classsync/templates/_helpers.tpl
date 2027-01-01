{{/* Labels that never change. A Deployment's selector cannot be edited after it is created. */}}
{{- define "classsync.selector" -}}
app.kubernetes.io/name: {{ .component }}
app.kubernetes.io/instance: {{ .root.Release.Name }}
{{- end }}

{{- define "classsync.labels" -}}
{{ include "classsync.selector" . }}
app.kubernetes.io/part-of: classsync
app.kubernetes.io/managed-by: {{ .root.Release.Service }}
helm.sh/chart: {{ .root.Chart.Name }}-{{ .root.Chart.Version }}
{{- end }}

{{- define "classsync.secretName" -}}
{{ .Values.secrets.existing | default (printf "%s-secrets" .Release.Name) }}
{{- end }}

{{- define "classsync.image" -}}
{{ .repository }}:{{ required "set backend.image.tag and frontend.image.tag" .tag }}
{{- end }}

{{/* The container may not gain privileges or write to its own image. */}}
{{- define "classsync.containerSecurity" -}}
allowPrivilegeEscalation: false
readOnlyRootFilesystem: true
capabilities:
  drop: [ALL]
{{- end }}
