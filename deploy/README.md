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

4. 커밋한 상태에서 PC에서 이미지를 만들어 서버로 보낸다. 태그는 커밋 해시 앞 7자리다. 자동 배포(아래)를 설정한 뒤에는 이 단계와 5단계가 필요 없다.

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

## 자동 배포 설정 (M6.5)

`main`에 push하면 [deploy.yml](../.github/workflows/deploy.yml)이 테스트하고, GHCR에 이미지를 올리고, Tailscale로 서버에 SSH 접속해 `deploy.sh 태그`를 실행한다. PR에서는 테스트만 돈다. 아래는 처음 한 번만 한다.

1. **배포 전용 계정과 키.** 서버에 배포 계정을 만들고 docker 그룹에 넣는다. PC에서 배포 전용 ed25519 키를 만든다(비밀번호 없이).

   ```bash
   sudo adduser --disabled-password --gecos "" <deploy-user>
   sudo usermod -aG docker <deploy-user>
   ssh-keygen -t ed25519 -N "" -C ledger-deploy -f ledger_deploy
   ```

   `ledger_deploy.pub` 내용을 서버 `/home/<deploy-user>/.ssh/authorized_keys`에 한 줄로 넣는다. 앞에 강제 명령을 붙여 `deploy.sh` 외에는 실행할 수 없게 한다.

   ```
   command="/home/<server-user>/server-config/ledger/deploy.sh",no-pty,no-port-forwarding,no-agent-forwarding,no-X11-forwarding ssh-ed25519 AAAA... ledger-deploy
   ```

   배포 계정이 `server-config/ledger/` 폴더에 들어가 `deploy.sh`를 실행하고 `.env`를 읽고 쓸 수 있어야 한다. 소유 그룹을 맞추거나 권한을 준다.

2. **GHCR 로그인.** 서버의 배포 계정으로 `read:packages` 권한만 있는 PAT로 로그인한다. 비공개 이미지를 받는 데 쓴다.

   ```bash
   sudo -u <deploy-user> docker login ghcr.io -u <github-user>
   ```

3. **Tailscale OAuth 클라이언트.** Tailscale 관리 화면에서 `auth_keys` 쓰기 권한과 태그 `tag:ci`를 가진 OAuth 클라이언트를 만든다. ACL에서 `tag:ci`가 서버의 22번 포트에만 접근하게 제한한다.

4. **known_hosts 한 줄.** 서버의 Tailscale 주소로 호스트 키를 받는다. 첫 칸이 `DEPLOY_HOST`와 같아야 한다.

   ```bash
   ssh-keyscan -t ed25519 <TAILSCALE_IP>
   ```

5. **GitHub 저장소 설정.** Settings → Environments에서 `production` 환경을 만들고 아래 시크릿을 넣는다.

   | 시크릿 | 값 |
   | --- | --- |
   | `DEPLOY_HOST` | `<TAILSCALE_IP>` |
   | `DEPLOY_USER` | `<deploy-user>` |
   | `DEPLOY_SSH_KEY` | `ledger_deploy` 개인 키 파일 내용 전체 |
   | `DEPLOY_KNOWN_HOSTS` | 4번 결과 한 줄 |
   | `TS_OAUTH_CLIENT_ID`, `TS_OAUTH_SECRET` | 3번 OAuth 클라이언트 |

   개인 키 파일은 시크릿에 넣은 뒤 PC에서 지운다.

6. **첫 실행 뒤 GHCR 패키지 확인.** 첫 push로 `ghcr.io/yeunsuk/portfolio-ledger` 패키지가 생기면 공개 범위가 비공개(Private)인지 확인한다.

**롤백:** Actions → "Test, build and deploy" → Run workflow에서 `tag`에 이전 태그(예: `sha-1a2b3c4`)를 넣고 실행한다. 테스트와 빌드 없이 그 이미지로 배포한다. 태그 목록은 GHCR 패키지 화면이나 서버 `docker images`에서 본다.

서버가 꺼져 있어 배포가 실패하면 그 실행을 다시 돌린다. 자동 재시도는 없다.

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
