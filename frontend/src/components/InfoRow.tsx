import styles from './InfoRow.module.css'

export function InfoRow({ rotulo, valor }: { rotulo: string; valor: string }) {
  return (
    <div className={styles.linha}>
      <dt className={styles.rotulo}>{rotulo}</dt>
      <dd className={styles.valor}>{valor}</dd>
    </div>
  )
}
