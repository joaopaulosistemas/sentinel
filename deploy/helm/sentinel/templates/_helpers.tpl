{{- define "sentinel.secretName" -}}
{{- if .Values.secrets.existingSecret -}}{{ .Values.secrets.existingSecret }}{{- else -}}{{ .Release.Name }}-sentinel{{- end -}}
{{- end -}}
{{- define "sentinel.dbUrl" -}}
{{- if .Values.database.internal -}}jdbc:postgresql://{{ .Release.Name }}-postgres:5432/sentinel_audit{{- else -}}{{ required "database.url é obrigatório quando database.internal=false" .Values.database.url }}{{- end -}}
{{- end -}}
{{- /*
Referência da imagem. Recebe (dict "image" "repo:tag" "digest" "sha256:..." "campo" "api.image").
Com digest: repo:tag@sha256:... (o conteúdo fica fixo). Sem digest: exige tag fixa, nunca :latest.
*/ -}}
{{- define "sentinel.image" -}}
{{- $imagem := required (printf "%s é obrigatório" .campo) .image -}}
{{- $digest := .digest | default "" -}}
{{- if $digest -}}
{{- if not (regexMatch "^sha256:[a-f0-9]{64}$" $digest) -}}
{{- fail (printf "%sDigest inválido: use sha256:<64 hex minúsculos>, recebido %q" .campo $digest) -}}
{{- end -}}
{{- printf "%s@%s" $imagem $digest -}}
{{- else -}}
{{- $nome := regexReplaceAll "^.*/" $imagem "" -}}
{{- if not (contains ":" $nome) -}}
{{- fail (printf "%s sem tag (%s): use uma tag fixa ou preencha %sDigest" .campo $imagem .campo) -}}
{{- end -}}
{{- if hasSuffix ":latest" $imagem -}}
{{- fail (printf "%s usa :latest (%s): use uma tag fixa ou preencha %sDigest" .campo $imagem .campo) -}}
{{- end -}}
{{- $imagem -}}
{{- end -}}
{{- end -}}
