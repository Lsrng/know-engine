# ES 官方镜像不含 IK，插件必须在镜像内装好：版本号与 ES 必须一字不差
ARG ES_VERSION=9.4.10
FROM docker.elastic.co/elasticsearch/elasticsearch:${ES_VERSION}

ARG ES_VERSION

RUN bin/elasticsearch-plugin install --batch \
      "https://release.infinilabs.com/analysis-ik/stable/elasticsearch-analysis-ik-${ES_VERSION}.zip"
