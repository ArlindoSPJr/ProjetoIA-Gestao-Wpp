import styles from './Avatar.module.css'

export type TomAvatar = 'neutro' | 'acento' | 'espera'

type Props = { tom?: TomAvatar; iniciais: string }

export function Avatar({ tom = 'neutro', iniciais }: Props) {
  return (
    <span className={styles.avatar} data-tom={tom}>
      {iniciais}
    </span>
  )
}
