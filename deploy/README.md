# 홈서버 배포

서버의 `server-config/ledger/`에 복사해서 쓰는 파일이다. 설계는 [DESIGN.md](../docs/DESIGN.md) 11장을 따른다.

| 파일                          | 하는 일                                 |
| --------------------------- | ------------------------------------ |
| `docker-compose.ledger.yml` | 컨테이너 실행 정의                           |
| `.env.example`              | 서버 값 양식. `.env`로 복사해서 채운다            |
| `deploy.sh sha-1a2b3c4` | 이미지 교체, 헬스체크, 알림. 이전 태그를 넣으면 롤백 |

## 처음 설치

1. 서버에서 포트가 비어 있는지 확인한다. 아무것도 나오지 않으면 된다.

   ```bash
   ss -ltn | grep ':<HOST_PORT> '
   ```

2. 데이터 폴더를 만들고, `.env`에 적을 사용자 번호로 소유자를 맞춘다.

   ```bash
   sudo install -d -o 1000 -g 1000 -m 700 <DATA_DIR>/portfolio-ledger
   ```

   해외 티커를 자동으로 찾으려면 NH 해외주식 종목마스터 파일을 이 폴더에 둔다. 컨테이너 안에서는 `/data/m_gtsstock.mst`로 보인다. 파일이 없으면 티커를 직접 입력한다. 새 종목이 안 찾히면 파일을 다시 받아 덮어쓰면 되고, 앱은 다음 가져오기 때 새 파일을 읽는다.

   ```bash
   curl -fsSo <DATA_DIR>/portfolio-ledger/m_gtsstock.mst https://www.nhplug.com/instruments/m_gtsstock.mst
   sudo chown 1000:1000 <DATA_DIR>/portfolio-ledger/m_gtsstock.mst
   ```

3. 이 폴더의 파일을 `server-config/ledger/`에 복사하고 `.env`를 채운다. `.env`가 그 저장소의 `.gitignore`에 있는지 확인한다.

4. 커밋한 상태에서 PC에서 이미지를 만들어 서버로 보낸다. 태그는 커밋 해시 앞 7자리다. CI/CD(M6.5)를 만들면 GHCR에서 받으므로 이 단계가 필요 없다.

   ```bash
   TAG=sha-$(git rev-parse HEAD | cut -c1-7)
   docker build --platform linux/amd64 -t ghcr.io/yeunsuk/portfolio-ledger:$TAG .
   docker save -o build/ledger.tar ghcr.io/yeunsuk/portfolio-ledger:$TAG
   scp build/ledger.tar <server-user>@<LAN_IP>:
   ```

5. 서버에서 이미지를 읽고 배포한다. `deploy.sh`는 이미 있는 이미지를 다시 받지 않는다.

   ```bash
   docker load -i ~/ledger.tar && rm ~/ledger.tar
   ~/server-config/ledger/deploy.sh sha-1a2b3c4
   ```

## 설치한 뒤

- LAN과 Tailscale 주소 둘 다에서 `http://주소:<HOST_PORT>/`가 열리는지 확인한다.
- 모니터링 도구에 `http://<LAN_IP>:<HOST_PORT>/actuator/health` 모니터를 추가한다.

## 데이터

백업하지 않는다. 거래내역은 증권사에서 다시 내려받아 가져오면 된다.

DB를 잃었을 때 다시 넣어야 하는 것은 아래뿐이다.

- 손으로 입력한 거래
- 계좌 이름
- 종목마스터 파일에 없는 해외 종목의 티커

나머지는 자동으로 다시 채워진다.

- 해외 티커: 데이터 폴더에 종목마스터 파일이 있으면 가져올 때 찾는다.
- 환율: `.env`에 ECOS 키가 있으면 다시 받는다.
- 국내 현재가: 공공데이터포털 키가 있으면 다시 받는다.
- 미국 현재가: PLUG 키가 있으면 다시 받는다.

샘플 DB(`ledger-demo.db`)는 앱을 켤 때마다 새로 만들므로 잃어도 된다.
